import Foundation
import XCTest
@testable import AccBot

final class DeleteAllDataTests: XCTestCase {
    func testEmptiesEveryTable() throws {
        let db = try DcaDatabase(path: temporaryFolder().appendingPathComponent("accbot.sqlite").path)
        let planId = try insertPlan(in: db)
        try insertPurchase(status: .completed, planId: planId, in: db)

        try db.deleteAllData()

        XCTAssertTrue(try db.planDao.getAll().isEmpty)
        XCTAssertTrue(try db.transactionDao.getAllTransactionsOnce().isEmpty)
        // The schema stays usable, so the user can start over right away.
        XCTAssertNoThrow(try insertPlan(in: db))
    }

    func testKeepsEverythingWhileAPurchaseIsPending() throws {
        let db = try DcaDatabase(path: temporaryFolder().appendingPathComponent("accbot.sqlite").path)
        let planId = try insertPlan(in: db)
        try insertPurchase(status: .pending, planId: planId, in: db)

        XCTAssertThrowsError(try db.transactionDao.checkPendingPurchases())
        XCTAssertThrowsError(try db.deleteAllData())
        XCTAssertEqual(try db.planDao.getAll().count, 1)
    }

    func testDatabaseFilesAreExcludedFromDeviceBackup() throws {
        let file = try temporaryFolder().appendingPathComponent("accbot.sqlite")
        let db = try DcaDatabase(path: file.path)
        DcaDatabase.excludeFromDeviceBackup(databaseAt: file)

        for path in [file.path, file.path + "-wal"] {
            let values = try URL(fileURLWithPath: path).resourceValues(forKeys: [.isExcludedFromBackupKey])
            XCTAssertEqual(values.isExcludedFromBackup, true, path)
        }
        XCTAssertTrue(try db.planDao.getAll().isEmpty)
    }

    func testRemovesOnlyAccBotExports() throws {
        let folder = try temporaryFolder()
        let export = folder.appendingPathComponent("accbot_backup_1.json")
        let other = folder.appendingPathComponent("other.json")
        try Data().write(to: export)
        try Data().write(to: other)

        ExportFiles.deleteAll(in: folder)

        XCTAssertFalse(FileManager.default.fileExists(atPath: export.path))
        XCTAssertTrue(FileManager.default.fileExists(atPath: other.path))
    }

    @discardableResult
    private func insertPlan(in db: DcaDatabase) throws -> Int64 {
        try db.planDao.insert(DcaPlan(exchange: .coinmate, crypto: "BTC", fiat: "CZK", amount: 500, frequency: .daily))
    }

    private func insertPurchase(status: TransactionStatus, planId: Int64, in db: DcaDatabase) throws {
        try db.transactionDao.insert(Transaction(
            planId: planId, exchange: .coinmate, crypto: "BTC", fiat: "CZK", fiatAmount: 500,
            cryptoAmount: 0.001, price: 500_000, fee: 0, status: status
        ))
    }

    private func temporaryFolder() throws -> URL {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        addTeardownBlock { try FileManager.default.removeItem(at: folder) }
        return folder
    }
}
