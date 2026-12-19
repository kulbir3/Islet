import AppKit

/// Pick any colour on screen with the system magnifier; its hex code goes to the clipboard.
@MainActor
enum ColorPicking {
    private static var sampler: NSColorSampler?

    static func pick(completion: @escaping @MainActor (String) -> Void) {
        let s = NSColorSampler()
        sampler = s
        s.show { color in
            Task { @MainActor in
                sampler = nil
                guard let c = color?.usingColorSpace(.sRGB) else { return }
                let hex = String(
                    format: "#%02X%02X%02X",
                    Int((c.redComponent * 255).rounded()),
                    Int((c.greenComponent * 255).rounded()),
                    Int((c.blueComponent * 255).rounded())
                )
                NSPasteboard.general.clearContents()
                NSPasteboard.general.setString(hex, forType: .string)
                completion(hex)
            }
        }
    }
}
