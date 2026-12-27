import AVFoundation
import Speech

/// Turns microphone audio into text on the phone.
protocol SpeechEngine: Sendable {
    func start(onText: @escaping @Sendable (String) -> Void) async throws
    func hear(_ buffer: AVAudioPCMBuffer)
    /// Finishes the last words and returns everything heard.
    func finish() async -> String
    func cancel() async
}

enum SpeechEngines {
    static func locale() async -> Locale? {
        if let l = await SpeechTranscriber.supportedLocale(equivalentTo: .current) { return l }
        return await SpeechTranscriber.supportedLocale(equivalentTo: Locale(identifier: "en-US"))
    }

    /// Apple's newer speech model if it's downloaded, otherwise the older one.
    static func best() async throws -> SpeechEngine {
        if SpeechTranscriber.isAvailable, let locale = await locale() {
            let have = await SpeechTranscriber.installedLocales.map { $0.identifier(.bcp47) }
            if have.contains(locale.identifier(.bcp47)) { return ModernSpeech(locale: locale) }
        }
        return try OlderSpeech()
    }

    /// Downloads the newer model once. Safe to call every launch.
    static func prepare() async {
        guard SpeechTranscriber.isAvailable, let locale = await locale() else { return }
        let module = ModernSpeech.transcriber(locale)
        if let request = try? await AssetInventory.assetInstallationRequest(supporting: [module]) {
            try? await request.downloadAndInstall()
        }
    }
}

final class ModernSpeech: SpeechEngine, @unchecked Sendable {
    static func transcriber(_ locale: Locale) -> SpeechTranscriber {
        SpeechTranscriber(locale: locale, transcriptionOptions: [], reportingOptions: [.volatileResults, .fastResults], attributeOptions: [])
    }

    private let lock = NSLock()
    private let transcriber: SpeechTranscriber
    private let analyzer: SpeechAnalyzer
    private let input: AsyncStream<AnalyzerInput>
    private let feed: AsyncStream<AnalyzerInput>.Continuation
    private var format: AVAudioFormat?
    private var converter: AVAudioConverter?
    private var results: Task<Void, Never>?
    private var settled = "", tentative = ""

    init(locale: Locale) {
        transcriber = Self.transcriber(locale)
        analyzer = SpeechAnalyzer(modules: [transcriber])
        (input, feed) = AsyncStream.makeStream()
    }

    private var text: String { (settled + tentative).trimmingCharacters(in: .whitespacesAndNewlines) }

    func start(onText: @escaping @Sendable (String) -> Void) async throws {
        let best = await SpeechAnalyzer.bestAvailableAudioFormat(compatibleWith: [transcriber])
        lock.withLock { format = best }
        results = Task { [weak self, transcriber] in
            do {
                for try await result in transcriber.results {
                    guard let self else { return }
                    let words = String(result.text.characters)
                    let all = self.lock.withLock {
                        if result.isFinal { self.settled += words; self.tentative = "" } else { self.tentative = words }
                        return self.text
                    }
                    onText(all)
                }
            } catch {} // whatever was heard so far is kept
        }
        try await analyzer.start(inputSequence: input)
    }

    func hear(_ buffer: AVAudioPCMBuffer) {
        lock.withLock {
            guard let format, let converted = convert(buffer, to: format) else { return }
            feed.yield(AnalyzerInput(buffer: converted))
        }
    }

    private func convert(_ buffer: AVAudioPCMBuffer, to format: AVAudioFormat) -> AVAudioPCMBuffer? {
        if converter?.inputFormat != buffer.format { converter = AVAudioConverter(from: buffer.format, to: format) }
        guard let converter else { return nil }
        let size = AVAudioFrameCount(Double(buffer.frameLength) * format.sampleRate / buffer.format.sampleRate) + 32
        guard let out = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: size) else { return nil }
        var given = false
        var error: NSError?
        converter.convert(to: out, error: &error) { _, status in
            status.pointee = given ? .noDataNow : .haveData
            defer { given = true }
            return given ? nil : buffer
        }
        return error == nil && out.frameLength > 0 ? out : nil
    }

    func finish() async -> String {
        feed.finish()
        // Don't let a stuck model hold up saving.
        let analyzer = analyzer, results = results
        await withTaskGroup(of: Void.self) { group in
            group.addTask {
                try? await analyzer.finalizeAndFinishThroughEndOfInput()
                await results?.value
            }
            group.addTask { try? await Task.sleep(for: .seconds(4)) }
            await group.next()
            results?.cancel()
            group.cancelAll()
        }
        return lock.withLock { text }
    }

    func cancel() async {
        feed.finish()
        results?.cancel()
        await analyzer.cancelAndFinishNow()
    }
}

/// SFSpeechRecognizer, for when the newer model isn't on the phone yet.
final class OlderSpeech: SpeechEngine, @unchecked Sendable {
    struct Unavailable: LocalizedError {
        var errorDescription: String? { "This phone can't turn speech into text offline in your language yet." }
    }

    private let lock = NSLock()
    private let recognizer: SFSpeechRecognizer
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var task: SFSpeechRecognitionTask?
    private var transcript = Transcript()
    private var onText: (@Sendable (String) -> Void)?
    private var session = 0
    private var ending = false, ended = false

    init() throws {
        guard let r = SFSpeechRecognizer(locale: .current) ?? SFSpeechRecognizer(locale: Locale(identifier: "en-US")),
              r.supportsOnDeviceRecognition else { throw Unavailable() }
        recognizer = r
    }

    func start(onText: @escaping @Sendable (String) -> Void) async throws {
        lock.withLock { self.onText = onText }
        listen()
    }

    private func listen() {
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.requiresOnDeviceRecognition = true
        request.shouldReportPartialResults = true
        let mine = lock.withLock { session += 1; self.request = request; return session }
        let task = recognizer.recognitionTask(with: request) { [weak self] result, error in
            self?.heard(result?.bestTranscription.formattedString, over: (result?.isFinal ?? false) || error != nil, session: mine)
        }
        lock.withLock { self.task = task }
    }

    private func heard(_ words: String?, over: Bool, session: Int) {
        let (text, again): (String?, Bool) = lock.withLock {
            guard session == self.session else { return (nil, false) }
            if let words { transcript.receive(words) }
            guard over else { return (transcript.text, false) }
            transcript.commit()
            if ending { ended = true }
            return (transcript.text, !ending && self.session < 20) // it gives up in long silences, so start again
        }
        if let text { onText?(text) }
        if again { listen() }
    }

    func hear(_ buffer: AVAudioPCMBuffer) { lock.withLock { request }?.append(buffer) }

    func finish() async -> String {
        lock.withLock { ending = true; return request }?.endAudio()
        for _ in 0..<50 where !lock.withLock({ ended }) { try? await Task.sleep(for: .milliseconds(50)) }
        await cancel()
        return lock.withLock { transcript.text }
    }

    func cancel() async {
        lock.withLock { session += 1000; ending = true; request = nil; return task }?.cancel()
    }
}
