import Foundation

/// The Mac's output volume, 0 to 100. Goes through AppleScript, which needs no extra permission.
enum SystemVolume {
    static func get() async -> Int? {
        guard let text = await AppleScriptBridge.run("output volume of (get volume settings)") else { return nil }
        return Int(text.trimmingCharacters(in: .whitespacesAndNewlines))
    }

    static func set(_ value: Int) async {
        let v = min(max(value, 0), 100)
        _ = await AppleScriptBridge.run("set volume output volume \(v)")
    }
}
