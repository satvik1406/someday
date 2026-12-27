import ActivityKit
import AVFoundation
import Observation
import Speech
import UIKit

/// Listens, turns speech into text on the phone, and hands it to the store.
/// Audio is never saved or sent anywhere.
@MainActor @Observable
final class Recorder {
    enum Phase { case idle, starting, listening, saving }
    enum Problem: LocalizedError {
        case needsPermission, noMicrophone
        var errorDescription: String? {
            switch self {
            case .needsPermission: "Allow the microphone and speech recognition in Settings, then try again."
            case .noMicrophone: "The microphone isn't available right now."
            }
        }
    }

    private(set) var phase = Phase.idle
    private(set) var text = ""
    private(set) var startedAt = Date.now
    /// Loudness from 0 to 1, for the animation.
    private(set) var level = 0.0
    var errorText: String?
    /// Set after recording in the app, so the screen can show what was found.
    var captured: UUID?

    @ObservationIgnored private let store: Store
    @ObservationIgnored private let nudges: Nudges
    @ObservationIgnored private var engine = AVAudioEngine()
    @ObservationIgnored private var speech: SpeechEngine?
    @ObservationIgnored private var session = 0
    @ObservationIgnored private var limit: Task<Void, Never>?
    @ObservationIgnored private var lastCardUpdate = Date.distantPast
    @ObservationIgnored private var card: Activity<RecordingAttributes>?
    @ObservationIgnored private var inApp = false
    @ObservationIgnored private var recent: [Int] = []
    /// The card update on its way to iOS. Only one at a time, so they can't arrive out of order.
    @ObservationIgnored private var cardUpdate: Task<Void, Never>?
    @ObservationIgnored private var shownText = ""
    /// Done or Cancel pressed before the microphone was ready.
    private enum Early { case finish, cancel }
    @ObservationIgnored private var early: Early?

    static let lastProblemKey = "lastLockScreenProblem"

    init(store: Store, nudges: Nudges) {
        self.store = store
        self.nudges = nudges
        NotificationCenter.default.addObserver(forName: AVAudioSession.interruptionNotification,
                                               object: nil, queue: .main) { [weak self] note in
            let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
            guard raw == AVAudioSession.InterruptionType.began.rawValue else { return }
            Task { @MainActor in await self?.finish() } // a phone call: keep what was said
        }
    }

    static var hasPermission: Bool {
        AVAudioApplication.shared.recordPermission == .granted
            && SFSpeechRecognizer.authorizationStatus() == .authorized
    }

    static func askPermission() async -> Bool {
        guard await AVAudioApplication.requestRecordPermission() else { return false }
        return await requestSpeech() == .authorized
    }

    private nonisolated static func requestSpeech() async -> SFSpeechRecognizerAuthorizationStatus {
        await withCheckedContinuation { done in
            SFSpeechRecognizer.requestAuthorization { done.resume(returning: $0) }
        }
    }

    // MARK: Entry points

    /// From the lock screen button.
    func toggleFromLockScreen() async {
        if phase == .listening { await finish(); return }
        guard phase == .idle else { return }
        do {
            inApp = false
            try await start(cardRequired: true)
            UserDefaults.standard.removeObject(forKey: Self.lastProblemKey)
        } catch {
            let e = error as NSError
            UserDefaults.standard.set("\(e.localizedDescription) (\(e.domain) \(e.code))", forKey: Self.lastProblemKey)
            await nudges.recordingCouldNotStart()
        }
    }

    /// From inside the app.
    func startInApp() async {
        guard phase == .idle else { return }
        errorText = nil
        captured = nil
        do {
            if !Self.hasPermission, await !Self.askPermission() { throw Problem.needsPermission }
            inApp = true
            try await start(cardRequired: false)
        } catch {
            errorText = error.localizedDescription
        }
    }

    // MARK: Recording

    private func start(cardRequired: Bool) async throws {
        guard phase == .idle else { return }
        guard Self.hasPermission else { throw Problem.needsPermission }
        phase = .starting
        text = ""
        level = 0
        recent = []
        early = nil
        shownText = ""
        lastCardUpdate = .distantPast
        startedAt = .now
        session += 1
        let mine = session
        do {
            for old in Activity<RecordingAttributes>.activities {
                await old.end(nil, dismissalPolicy: .immediate)
            }
            card = nil
            do {
                card = try Activity.request(
                    attributes: RecordingAttributes(startedAt: startedAt),
                    content: .init(state: .init(phase: .listening, text: ""), staleDate: nil))
            } catch where !cardRequired {}

            try await activateMicrophone()
            let speech = try await SpeechEngines.best()
            self.speech = speech
            try await speech.start { [weak self] words in
                Task { @MainActor in self?.heard(words, session: mine) }
            }
            engine = AVAudioEngine() // picks up the microphone settings just applied
            let format = engine.inputNode.outputFormat(forBus: 0)
            guard format.sampleRate > 0, format.channelCount > 0 else { throw Problem.noMicrophone }
            Self.tap(engine.inputNode, format: format, speech: speech) { [weak self] loud in
                Task { @MainActor in self?.loudness(loud) }
            }
            engine.prepare()
            try engine.start()
        } catch {
            stopAudio()
            await speech?.cancel()
            speech = nil
            await card?.end(nil, dismissalPolicy: .immediate)
            card = nil
            phase = .idle
            throw error
        }
        phase = .listening
        Brain.warmUp()
        limit = Task { [weak self] in
            try? await Task.sleep(for: .seconds(180))
            if !Task.isCancelled { await self?.finish() }
        }
        switch early {
        case .finish: await finish()
        case .cancel: await cancel()
        case nil: break
        }
    }

    /// Outside the main actor, because audio arrives on its own thread.
    private nonisolated static func tap(_ node: AVAudioInputNode, format: AVAudioFormat, speech: SpeechEngine,
                                        onLevel: @escaping @Sendable (Double) -> Void) {
        node.installTap(onBus: 0, bufferSize: 2048, format: format) { buffer, _ in
            speech.hear(buffer)
            guard let samples = buffer.floatChannelData?[0], buffer.frameLength > 0 else { return }
            var sum: Float = 0
            for i in 0..<Int(buffer.frameLength) { sum += samples[i] * samples[i] }
            let decibels = 20 * log10(max(sqrt(sum / Float(buffer.frameLength)), 0.000_01))
            onLevel(Double(min(max((decibels + 50) / 40, 0), 1)))
        }
    }

    /// iOS can refuse the microphone for a moment when started from the lock
    /// screen, so try a few times, then try sharing audio with other apps.
    private func activateMicrophone() async throws {
        let audio = AVAudioSession.sharedInstance()
        var failure: Error = Problem.noMicrophone
        for attempt in 0..<4 {
            do {
                if attempt < 2 {
                    try audio.setCategory(.record, mode: .default)
                } else {
                    try audio.setCategory(.playAndRecord, mode: .default, options: [.mixWithOthers])
                }
                try audio.setActive(true)
                return
            } catch {
                failure = error
                try? await Task.sleep(for: .milliseconds(250))
            }
        }
        throw failure
    }

    private func heard(_ words: String, session: Int) {
        guard session == self.session, phase == .listening || phase == .starting else { return }
        text = words
    }

    /// Moves the bars here and on the lock screen card.
    private func loudness(_ loud: Double) {
        guard phase == .listening || phase == .starting else { return }
        level = loud
        recent.append(Int((loud * 10).rounded()))
        // Redraw sparingly: a tap that lands during a redraw can be lost.
        let wait = lastCardUpdate == .distantPast ? 0 : 1.5
        guard let card, cardUpdate == nil, early == nil, Date.now.timeIntervalSince(lastCardUpdate) > wait else { return }
        guard wait == 0 || text != shownText || recent.suffix(12).contains(where: { $0 > 3 }) else { return }
        shownText = text
        lastCardUpdate = .now
        recent = Array(recent.suffix(24))
        var state = Self.state(.listening, String(text.suffix(140))).state
        state.bars = recent
        let content = ActivityContent(state: state, staleDate: nil)
        cardUpdate = Task { await card.update(content); cardUpdate = nil }
    }

    private static func state(_ phase: RecordingAttributes.Phase, _ text: String, _ id: UUID? = nil) -> ActivityContent<RecordingAttributes.ContentState> {
        .init(state: .init(phase: phase, text: text, itemID: id), staleDate: nil)
    }

    func finish() async {
        if phase == .starting { early = .finish; return }
        guard phase == .listening else { return }
        let time = BackgroundTime()
        phase = .saving
        limit?.cancel()
        let finished = card
        card = nil
        await cardUpdate?.value // or it could bring the Done button back
        await finished?.update(Self.state(.saving, String(text.suffix(140))))
        engine.stop()
        engine.inputNode.removeTap(onBus: 0)
        let final = await speech?.finish() ?? ""
        speech = nil
        stopAudio()

        // Saved before anything clever happens, so a thought is never lost.
        if !final.isEmpty { text = final }
        let id = store.add(text)
        let heard = id.flatMap { store.obey($0) }
        let left = id.flatMap { store.item($0) }?.said // new tasks still to sort
        phase = .idle
        if inApp {
            captured = left == nil ? nil : id
            if id == nil { errorText = "I didn't catch anything. Try again?" }
        }
        Task {
            defer { time.end() }
            guard let id else {
                await finished?.update(Self.state(.failed, "I didn't catch anything."))
                try? await Task.sleep(for: .seconds(3))
                await finished?.end(nil, dismissalPolicy: .immediate)
                return
            }
            let sorting = Task { await store.sortPending() }
            if let heard, !heard.line.isEmpty {
                try? await Task.sleep(for: .seconds(0.7)) // let the box catch the notes first
                await finished?.update(savedCard(id, heard.line, ticked: heard.ticked))
                try? await Task.sleep(for: .seconds(1.6))
            }
            if !inApp, store.box.question(for: id) != nil {
                await finished?.update(savedCard(id))
                await sorting.value
                return
            }
            // The card shows a tick and leaves. It only waits for the sorting if
            // there might be something to ask.
            if inApp || !Tidy.mightAsk(left ?? "", parser: WhenParser(now: .now, calendar: .current)) {
                try? await Task.sleep(for: .seconds(2.2)) // long enough to see the box shut
                await finished?.end(nil, dismissalPolicy: .immediate)
                await sorting.value
                return
            }
            await sorting.value
            guard store.box.question(for: id) != nil else {
                await finished?.end(nil, dismissalPolicy: .immediate)
                return
            }
            await finished?.update(savedCard(id)) // stays until it's answered or the app is opened
        }
    }

    private func savedCard(_ capture: UUID, _ line: String? = nil, ticked: Int = 0) -> ActivityContent<RecordingAttributes.ContentState> {
        let found = store.box.items.filter { $0.capture == capture && $0.doneAt == nil }
        let lines = found.map { i in i.text + (i.due.map { " (\(DueText.short($0, hasTime: i.hasTime)))" } ?? "") }
        let q = line == nil ? store.box.question(for: capture) : nil
        var state = RecordingAttributes.ContentState(phase: .saved, text: String(lines.joined(separator: "\n").prefix(400)), itemID: q?.id ?? capture,
                                                     question: q?.text, choices: q?.choices.map(\.label))
        state.line = line.map { String($0.prefix(140)) }
        state.ticked = ticked
        return .init(state: state, staleDate: nil)
    }

    /// From the lock screen card.
    func answer(_ question: UUID, choice: Int) async {
        guard let q = store.box.question(for: question) else { return } // a second tap
        let ticked = store.answer(question, choice: choice)
        let capture = q.capture ?? q.id
        for old in Activity<RecordingAttributes>.activities where old.content.state.itemID == question {
            await old.update(savedCard(capture, ticked > 0 ? "Ticked off" : "All set", ticked: ticked))
            try? await Task.sleep(for: .seconds(1.6))
            if store.box.question(for: capture) != nil { // there was more than one
                await old.update(savedCard(capture))
                continue
            }
            await old.end(nil, dismissalPolicy: .immediate)
        }
    }

    /// Unanswered questions show inside the app, so the card isn't needed once it's open.
    func clearOldCards() async {
        guard phase == .idle else { return }
        for old in Activity<RecordingAttributes>.activities where old.content.state.question != nil {
            await old.end(nil, dismissalPolicy: .immediate)
        }
    }

    func cancel() async {
        if phase == .starting { early = .cancel; return }
        guard phase == .listening else { return }
        limit?.cancel()
        stopAudio()
        phase = .idle
        let old = card, listener = speech
        card = nil
        speech = nil
        await old?.end(nil, dismissalPolicy: .immediate)
        await listener?.cancel()
    }

    private func stopAudio() {
        session += 1 // ignore late results
        engine.stop()
        engine.inputNode.removeTap(onBus: 0)
        level = 0
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    #if DEBUG
    /// Shows the recording screen without a microphone, for screenshots.
    func pretend(_ words: String) { Task { while phase == .listening { level = .random(in: 0.1...0.9); try? await Task.sleep(for: .milliseconds(120)) } }; phase = .listening; text = words; level = 0.6; startedAt = .now }
    #endif
}

/// Asks iOS for a little time to finish saving after the recording stops.
@MainActor
private final class BackgroundTime {
    private var id = UIBackgroundTaskIdentifier.invalid
    init() {
        id = UIApplication.shared.beginBackgroundTask { [weak self] in
            Task { @MainActor in self?.end() }
        }
    }
    func end() {
        guard id != .invalid else { return }
        UIApplication.shared.endBackgroundTask(id)
        id = .invalid
    }
}
