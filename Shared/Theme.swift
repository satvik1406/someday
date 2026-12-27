import SwiftUI
import UIKit

extension Color {
    init(light: UInt32, dark: UInt32) {
        func make(_ hex: UInt32) -> UIColor {
            UIColor(red: CGFloat(hex >> 16 & 255) / 255, green: CGFloat(hex >> 8 & 255) / 255, blue: CGFloat(hex & 255) / 255, alpha: 1)
        }
        self.init(uiColor: UIColor { $0.userInterfaceStyle == .dark ? make(dark) : make(light) })
    }

    init(hex: UInt32) { self.init(light: hex, dark: hex) }

    static let paper = Color(light: 0xF8F1F5, dark: 0x170A13)
    static let card = Color(light: 0xFFFFFF, dark: 0x291522)
    static let ink = Color(light: 0x2A0F22, dark: 0xFBEFF6)
    static let softInk = Color(light: 0x6D4B62, dark: 0xC5A3B8)
    static let accent = Color(light: 0x7A2A5C, dark: 0xF0A8D0)
    static let late = Color(light: 0xB3260A, dark: 0xFF9A7D)
    static let record = Color(light: 0xFF5A2E, dark: 0xFF6A40)
    static let deep = Color(light: 0x3A1130, dark: 0x3A1130)
    static let onRecord = Color(light: 0x2A0F22, dark: 0x2A0F22)
}

extension Font {
    /// Rounded lettering that still follows the phone's text size setting.
    static func display(_ style: Font.TextStyle) -> Font {
        .system(style, design: .rounded, weight: .bold)
    }
}
