import SwiftUI

/// Takes the place of the usual bottom bar while picking several things.
struct SelectBar: View {
    let picked: Set<UUID>
    let all: Set<UUID>
    /// Nil where things have already been deleted once or finished.
    var softDelete: (() -> Void)?
    let erase: () -> Void
    let pickAll: (Bool) -> Void
    @State private var asking = false

    var body: some View {
        HStack(spacing: 10) {
            Button(picked == all ? "Select none" : "Select all") { withAnimation(.snappy) { pickAll(picked != all) } }
                .buttonStyle(WideButton(main: false))
            Button(picked.isEmpty ? "Delete" : "Delete \(picked.count)", systemImage: "trash") { asking = true }
                .buttonStyle(WideButton(main: true))
                .contentTransition(.numericText())
                .disabled(picked.isEmpty)
                .opacity(picked.isEmpty ? 0.45 : 1)
                .confirmationDialog("Delete \(picked.count) \(picked.count == 1 ? "thing" : "things")?", isPresented: $asking, titleVisibility: .visible) {
                    Button("Delete forever", role: .destructive, action: erase)
                    if let softDelete { Button("Move to Recently deleted", action: softDelete) }
                    Button("Cancel", role: .cancel) {}
                } message: { Text("Delete forever can't be undone.") }
        }
        .padding(.horizontal, 16)
        .padding(.bottom, 8)
    }
}

/// Makes a whole row tap to pick. `picked` is nil when not selecting.
struct Pickable: ViewModifier {
    let name: String
    let picked: Bool?
    let toggle: () -> Void

    func body(content: Content) -> some View {
        content
            .allowsHitTesting(picked == nil)
            .accessibilityHidden(picked != nil)
            .overlay {
                if let picked {
                    Button { withAnimation(.snappy) { toggle() } } label: { Color.clear.contentShape(Rectangle()) }
                        .buttonStyle(.plain)
                        .accessibilityLabel(name)
                        .accessibilityAddTraits(picked ? .isSelected : [])
                }
            }
    }
}

struct PickMark: View {
    let picked: Bool
    var body: some View {
        Image(systemName: picked ? "checkmark.circle.fill" : "circle").font(.title2)
            .foregroundStyle(picked ? Color.accent : Color.softInk)
            .contentTransition(.symbolEffect(.replace))
    }
}

extension Set where Element == UUID {
    mutating func toggle(_ id: UUID) { if remove(id) == nil { insert(id) } }
}
