import SwiftUI

extension Kind {
    /// Strong enough for icons on a card.
    var color: Color {
        switch self {
        case .call: Color(light: 0x1F6F8B, dark: 0x8AD4EC)
        case .buy: Color(light: 0xB34700, dark: 0xFFB27A)
        case .errand: Color(light: 0x8A5A00, dark: 0xF2C766)
        case .home: Color(light: 0x4B5A9E, dark: 0xAEBBFF)
        case .make: Color(light: 0xB3265E, dark: 0xFF9CC4)
        case .learn: Color(light: 0x6B3FA0, dark: 0xCDB0FF)
        case .goOut: Color(light: 0x0F7A5A, dark: 0x86E0BD)
        case .watch: Color(light: 0x3A5FBF, dark: 0xA3C2FF)
        case .health: Color(light: 0xB3261E, dark: 0xFFA39B)
        case .admin: Color(light: 0x00757A, dark: 0x7FDCD6)
        case .idea: Color(light: 0x7A6A00, dark: 0xEBDD6E)
        }
    }
    /// A light version for large cards with dark text, the same in both themes.
    var pastel: Color { Color(hex: pastelHex) }
    var pastelHex: UInt32 {
        switch self {
        case .call: 0x8AD4EC
        case .buy: 0xFFB27A
        case .errand: 0xF2C766
        case .home: 0xAEBBFF
        case .make: 0xFF9CC4
        case .learn: 0xCDB0FF
        case .goOut: 0x86E0BD
        case .watch: 0xA3C2FF
        case .health: 0xFFA39B
        case .admin: 0x7FDCD6
        case .idea: 0xEBDD6E
        }
    }
}

/// Opens the recording screen out of the mic button, and closes it back in.
struct FromMic: Transition {
    func body(content: Content, phase: TransitionPhase) -> some View {
        content.mask {
            GeometryReader { g in
                let size = 2.3 * max(g.size.width, g.size.height)
                Circle().frame(width: size, height: size)
                    .scaleEffect(phase.isIdentity ? 1 : 0.001)
                    .position(x: g.size.width - 48, y: g.size.height - 74)
            }
            .ignoresSafeArea()
        }
    }
}

/// Slow moving colour that swells with the voice.
struct VoiceBackground: View {
    var level: Double
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        TimelineView(.animation(minimumInterval: 1 / 30, paused: still)) { time in
            let t = time.date.timeIntervalSinceReferenceDate
            let x = Float(sin(t * 0.7) * 0.16), y = Float(cos(t * 0.5) * 0.12)
            let push = Float(level) * 0.2
            MeshGradient(width: 3, height: 3, points: [
                [0, 0], [0.5 + x, 0], [1, 0],
                [0, 0.5 + y], [0.5 - x, 0.62 - push + y], [1, 0.5 - y],
                [0, 1], [0.5 + x, 1], [1, 1]
            ], colors: [
                Color(hex: 0x2A0B24), Color(hex: 0x3A1130), Color(hex: 0x2B1240),
                Color(hex: 0x3A1130), Color(hex: 0x5C1D47), Color(hex: 0x3A1130),
                Color(hex: 0x7A1F3F), Color(hex: 0x8E2B2A), Color(hex: 0x5C1D47)
            ])
        }
        .animation(.easeOut(duration: 0.25), value: level)
        .ignoresSafeArea()
    }
}

/// The last couple of seconds of sound.
struct Waveform: View {
    var level: Double
    @State private var bars = [Double](repeating: 0.05, count: 32)

    var body: some View {
        HStack(spacing: 4) {
            ForEach(bars.indices, id: \.self) { i in
                Capsule().fill(Color.record).frame(maxWidth: 6).frame(height: 6 + 58 * bars[i])
            }
        }
        .frame(height: 66)
        .task {
            while !Task.isCancelled {
                withAnimation(.linear(duration: 0.08)) { bars.removeFirst(); bars.append(max(0.05, current)) }
                try? await Task.sleep(for: .milliseconds(80))
            }
        }
        .onChange(of: level, initial: true) { current = level }
        .accessibilityHidden(true)
    }
    @State private var current = 0.0
}

/// Words that settle in one at a time as they're heard.
struct HeardWords: View {
    var text: String
    var body: some View {
        let words = text.split(separator: " ").map(String.init)
        Flow(spacing: 9, line: 4) {
            ForEach(Array(words.enumerated()), id: \.offset) { _, word in
                Text(word).transition(.blurReplace.combined(with: .offset(y: 10)))
            }
        }
        .animation(.smooth(duration: 0.35), value: words.count)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(text)
    }
}

struct Flow: Layout {
    var spacing: CGFloat
    var line: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 320
        return CGSize(width: width, height: places(subviews, width: width).height)
    }
    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        for (view, p) in zip(subviews, places(subviews, width: bounds.width).points) {
            view.place(at: CGPoint(x: bounds.minX + p.x, y: bounds.minY + p.y), proposal: ProposedViewSize(width: bounds.width, height: nil))
        }
    }
    private func places(_ views: Subviews, width: CGFloat) -> (points: [CGPoint], height: CGFloat) {
        var x: CGFloat = 0, y: CGFloat = 0, tall: CGFloat = 0
        var points: [CGPoint] = []
        for v in views {
            let size = v.sizeThatFits(ProposedViewSize(width: width, height: nil))
            if x > 0, x + size.width > width { x = 0; y += tall + line; tall = 0 }
            points.append(CGPoint(x: x, y: y))
            x += size.width + spacing
            tall = max(tall, size.height)
        }
        return (points, y + tall)
    }
}

/// A small pop of dots when something is finished.
struct Burst: View {
    var on: Bool
    var color: Color
    @Environment(\.accessibilityReduceMotion) private var still

    var body: some View {
        ZStack {
            if !still {
                ForEach(0..<10, id: \.self) { i in
                    Circle().fill(i.isMultiple(of: 2) ? color : Color.record)
                        .frame(width: i.isMultiple(of: 2) ? 7 : 5)
                        .offset(y: on ? -36 : -8)
                        .rotationEffect(.degrees(Double(i) * 36))
                        .scaleEffect(on ? 0.9 : 0.2)
                        .opacity(on ? 0 : 0.001)
                        .animation(on ? .easeOut(duration: 0.5) : nil, value: on)
                }
                Circle().strokeBorder(color, lineWidth: on ? 0.5 : 6)
                    .scaleEffect(on ? 1.9 : 0.8).opacity(on ? 0 : 0.001)
                    .animation(on ? .easeOut(duration: 0.5) : nil, value: on)
            }
        }
        .frame(width: 40, height: 40)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

/// Today's progress, filling as things get done.
struct DayRing: View {
    var done: Int
    var left: Int
    private var part: Double { done + left == 0 ? 0 : Double(done) / Double(done + left) }

    var body: some View {
        ZStack {
            Circle().stroke(Color.accent.opacity(0.18), lineWidth: 7)
            Circle().trim(from: 0, to: part)
                .stroke(AngularGradient(colors: [.record, .accent, .record], center: .center), style: StrokeStyle(lineWidth: 7, lineCap: .round))
                .rotationEffect(.degrees(-90))
            if left == 0, done > 0 {
                Image(systemName: "checkmark").font(.headline.weight(.bold)).transition(.scale.combined(with: .opacity))
            } else {
                Text("\(left)").font(.display(.headline)).contentTransition(.numericText(value: Double(left)))
            }
        }
        .frame(width: 52, height: 52)
        .animation(.spring(duration: 0.7, bounce: 0.25), value: part)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(done) done today, \(left) left")
    }
}

/// Light sweeping across text while the model is thinking.
struct Shimmer: ViewModifier {
    @State private var moving = false
    @Environment(\.accessibilityReduceMotion) private var still
    func body(content: Content) -> some View {
        content.overlay {
            if !still {
                GeometryReader { g in
                    LinearGradient(colors: [.clear, .record, .clear], startPoint: .leading, endPoint: .trailing)
                        .frame(width: g.size.width * 0.6)
                        .offset(x: moving ? g.size.width * 1.1 : -g.size.width * 0.7)
                }
                .mask { content }
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            }
        }
        .onAppear { withAnimation(.easeInOut(duration: 1.5).repeatForever(autoreverses: false)) { moving = true } }
    }
}

/// Slides in slightly after the one before it.
struct Staggered: ViewModifier {
    var index: Int
    @State private var here = false
    @Environment(\.accessibilityReduceMotion) private var still
    func body(content: Content) -> some View {
        content
            .opacity(here ? 1 : 0)
            .offset(y: here || still ? 0 : 36)
            .scaleEffect(here || still ? 1 : 0.92)
            .onAppear { withAnimation(.spring(duration: 0.55, bounce: 0.3).delay(Double(index) * 0.09)) { here = true } }
    }
}

/// A soft glow behind the mic, so the main button feels awake.
struct Breathing: View {
    @Environment(\.accessibilityReduceMotion) private var still
    @State private var big = false
    var body: some View {
        Circle().fill(Color.record.opacity(0.28)).scaleEffect(big ? 1.28 : 1)
            .onAppear {
                guard !still else { return }
                withAnimation(.easeInOut(duration: 2.2).repeatForever(autoreverses: true)) { big = true }
            }
            .accessibilityHidden(true)
    }
}
