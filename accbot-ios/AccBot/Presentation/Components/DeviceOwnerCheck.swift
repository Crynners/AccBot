import Foundation
import LocalAuthentication

/// Asks for Face ID, Touch ID or the passcode before API keys leave the app.
enum DeviceOwnerCheck {
    /// Phones without a passcode have nothing to check against, so they pass.
    static func confirm(reason: String) async -> Bool {
        let context = LAContext()
        var error: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &error) else {
            return error?.code == LAError.passcodeNotSet.rawValue
        }
        return (try? await context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason)) ?? false
    }

    static var exportKeysReason: String {
        String(localized: "Confirm it is you. The file will contain API keys.")
    }
}
