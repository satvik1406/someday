import SwiftUI

/// The box itself: opens up while you talk, catches what you say, shuts when you're done.
/// Every part stays on screen in every stage, so iOS can animate between them.
struct ThoughtBox: View {
    enum Stage: Hashable { case shut, listening, caught, cheering, asking, missed }
    var stage: Stage
    /// How many notes are floating above the box.
    var notes = 0
    /// Recent loudness, 0 to 10.
    var bars: [Int] = []

    private static let kinds: [(icon: String, color: Color, x: CGFloat, y: CGFloat, tilt: Double)] = [
        ("phone.fill", Color(hex: 0x8AD4EC), -13, 41, -10),
        ("cart.fill", Color(hex: 0xF6D77A), 14, 38, 9),
        ("heart.fill", Color(hex: 0xFF9CC4), -1, 23, -4),
        ("graduationcap.fill", Color(hex: 0xCDB0FF), -24, 17, -14),
        ("map.fill", Color(hex: 0x86E0BD), 24, 14, 13)
    ]
    private var open: Bool { stage == .listening || stage == .asking || stage == .cheering }

    var body: some View {
        ZStack {
            ForEach(0..<5, id: \.self) { i in note(i) }
            question
            flap(left: true)
            flap(left: false)
            RoundedRectangle(cornerRadius: 12)
                .fill(LinearGradient(colors: [Self.top, Self.bottom], startPoint: .top, endPoint: .bottom))
                .frame(width: 66, height: 46).position(x: 50, y: 79)
            face.position(x: 50, y: 79)
        }
        .frame(width: 100, height: 104)
        .accessibilityHidden(true)
    }

    private static let top = Color(hex: 0xE9B8FF)
    private static let bottom = Color(hex: 0xB58CFF)
    private static let dark = Color(hex: 0x2A0F26)

    private func note(_ i: Int) -> some View {
        let k = Self.kinds[i], cheering = stage == .cheering, out = cheering || stage == .listening && i < notes
        let loud = i < bars.count ? CGFloat(bars[bars.count - 1 - i]) : 0
        return Image(systemName: cheering ? "checkmark" : k.icon)
            .font(.system(size: 11, weight: .bold)).foregroundStyle(Self.dark)
            .frame(width: 22, height: 22)
            .background(k.color, in: RoundedRectangle(cornerRadius: 7))
            .rotationEffect(.degrees(out ? k.tilt * Double(0.4 + loud / 6) : 0))
            .scaleEffect(out ? 1 : 0.55)
            .position(x: 50 + (out ? k.x : 0), y: out ? k.y + 4 - loud : 80)
            .animation(.spring(duration: 0.6, bounce: 0.3), value: bars)
            .animation(.spring(duration: 0.55, bounce: out ? 0.4 : 0).delay(Double(i) * 0.07), value: out)
    }

    private var question: some View {
        let out = stage == .asking
        return Text("?").font(.system(size: 22, weight: .heavy, design: .rounded)).foregroundStyle(Self.dark)
            .frame(width: 34, height: 34)
            .background(Color(hex: 0xF6D77A), in: RoundedRectangle(cornerRadius: 11))
            .rotationEffect(.degrees(out ? 8 : -30))
            .scaleEffect(out ? 1 : 0.4)
            .position(x: 50, y: out ? 28 : 80)
            .animation(.spring(duration: 0.6, bounce: 0.45).delay(out ? 0.2 : 0), value: out)
    }

    private func flap(left: Bool) -> some View {
        RoundedRectangle(cornerRadius: 4)
            .fill(Color(hex: 0xF3D3FF))
            .frame(width: 35, height: 9)
            .rotationEffect(.degrees(open ? (left ? -122 : 122) : 0), anchor: left ? .leading : .trailing)
            .position(x: left ? 33 : 67, y: 56)
            .animation(.spring(duration: 0.5, bounce: 0.4).delay(open ? 0 : 0.5), value: open)
    }

    private var face: some View {
        let happy = stage == .caught || stage == .cheering
        return ZStack {
            ForEach([-1.0, 1.0], id: \.self) { side in
                Capsule().fill(Self.dark).frame(width: 6, height: stage == .missed ? 2.5 : 9)
                    .opacity(happy ? 0 : 1).offset(x: side * 12, y: open ? -7 : -4)
                Curve(up: true).stroke(Self.dark, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                    .frame(width: 10, height: 5).opacity(happy ? 1 : 0).offset(x: side * 12, y: -5)
                Ellipse().fill(Color(hex: 0xFF8FC0)).frame(width: 9, height: 5)
                    .offset(x: side * 21, y: 3)
            }
            Ellipse().fill(Self.dark)
                .frame(width: 8, height: 4 + CGFloat(bars.last ?? 0) * 0.7)
                .opacity(open && !happy ? 1 : 0).offset(y: 6)
                .animation(.smooth(duration: 0.4), value: bars)
            Curve(up: false).stroke(Self.dark, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                .frame(width: 12, height: 5).opacity(open && !happy || stage == .missed ? 0 : 1).offset(y: 5)
        }
        .animation(.smooth(duration: 0.25).delay(stage == .caught ? 0.6 : 0), value: stage)
    }
}

private struct Curve: Shape {
    var up: Bool
    func path(in r: CGRect) -> Path {
        Path { p in
            p.move(to: CGPoint(x: r.minX, y: up ? r.maxY : r.minY))
            p.addQuadCurve(to: CGPoint(x: r.maxX, y: up ? r.maxY : r.minY),
                           control: CGPoint(x: r.midX, y: up ? r.minY - r.height : r.maxY + r.height))
        }
    }
}

extension ThoughtBox {
    /// The whole box shrunk to fit a small space.
    func small(_ height: CGFloat) -> some View {
        scaleEffect(height / 58, anchor: .bottom)
            .frame(width: height * 72 / 58, height: height, alignment: .bottom)
    }
}
