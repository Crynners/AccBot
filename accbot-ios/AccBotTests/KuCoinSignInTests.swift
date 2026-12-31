import CryptoKit
import Foundation
import XCTest
@testable import AccBot

/// KuCoin's API secret is a UUID and signs as plain text, the same way KuCoin's own SDK does it.
final class KuCoinSignInTests: XCTestCase {
    /// Made up, in the format KuCoin issues.
    private let uuidSecret = "00000000-1111-2222-3333-444444444444"
    /// base64(HMAC-SHA256(uuidSecret, "test-passphrase")), computed outside the app.
    private let signedPassphrase = "9lFIPg92nroFjjRTDBEXy2FREqpFyIzo/88qkYbqaEk="

    override func tearDown() {
        StubProtocol.request = nil
        super.tearDown()
    }

    func testKeyCheckIsSignedWithThePlainTextSecret() async throws {
        let config = URLSessionConfiguration.ephemeral
        config.protocolClasses = [StubProtocol.self]
        let api = KuCoinApi(
            credentials: ExchangeCredentials(
                exchange: .kucoin, apiKey: "key", apiSecret: uuidSecret, passphrase: "test-passphrase"
            ),
            baseUrl: "https://api.kucoin.com",
            client: NetworkClient(session: URLSession(configuration: config))
        )

        let valid = try await api.validateCredentials()

        XCTAssertTrue(valid)
        let request = try XCTUnwrap(StubProtocol.request)
        let timestamp = try XCTUnwrap(request.value(forHTTPHeaderField: "KC-API-TIMESTAMP"))
        let signature = HMAC<SHA256>.authenticationCode(
            for: Data("\(timestamp)GET/api/v1/accounts".utf8),
            using: SymmetricKey(data: Data(uuidSecret.utf8))
        )
        XCTAssertEqual(request.value(forHTTPHeaderField: "KC-API-PASSPHRASE"), signedPassphrase)
        XCTAssertEqual(request.value(forHTTPHeaderField: "KC-API-SIGN"), Data(signature).base64EncodedString())
    }
}

private final class StubProtocol: URLProtocol {
    static var request: URLRequest?

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        Self.request = request
        guard let url = request.url,
              let response = HTTPURLResponse(
                  url: url, statusCode: 200, httpVersion: nil, headerFields: nil
              ) else { return }
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(#"{"code":"200000","data":[]}"#.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }

    override func stopLoading() {}
}
