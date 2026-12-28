import Foundation

/// Temporary files handed to the share sheet: backups, shared plans and CSV exports.
enum ExportFiles {
    private static let prefix = "accbot_"

    /// Removes exports left behind when the app was closed while the share sheet was open.
    static func deleteAll(in directory: URL = FileManager.default.temporaryDirectory) {
        let files = (try? FileManager.default.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil)) ?? []
        for file in files where file.lastPathComponent.hasPrefix(prefix) {
            try? FileManager.default.removeItem(at: file)
        }
    }
}
