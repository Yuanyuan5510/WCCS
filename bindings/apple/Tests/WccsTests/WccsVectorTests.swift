// WCCS Swift binding — reproducibility and lifecycle tests.
// SPDX-License-Identifier: Apache-2.0
import CryptoKit
import Foundation
import XCTest
@testable import Wccs

final class WccsVectorTests: XCTestCase {
    static let expected =
        "30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68"

    private static func hex(_ data: Data) -> String {
        data.map { String(format: "%02x", $0) }.joined()
    }

    private static func digest(_ indices: [Int32]) -> String {
        let bytes = indices.map { UInt8(truncatingIfNeeded: $0) }
        return hex(Data(SHA256.hash(data: Data(bytes))))
    }

    func testFixedVectorMatchesCReference() throws {
        let weights = [UInt64](repeating: 1, count: 10)
        var seq = [Int32]()
        let c = try Wccs(weights: weights, L: 3, betaQ: 0, alphaQ: 0,
                         R: 1000, seed: 42, streamId: 0)
        for _ in 0..<100 { seq.append(try c.sample()) }
        XCTAssertEqual(c.step, 100)
        c.close()
        XCTAssertEqual(Self.digest(seq), Self.expected)
    }

    func testBatchEqualsRepeatedSingleCalls() throws {
        let weights = [UInt64](repeating: 1, count: 10)
        var batched: [Int32] = []
        var singles: [Int32] = []
        do {
            let a = try Wccs(weights: weights, L: 3, betaQ: 0, alphaQ: 0,
                             R: 1000, seed: 42, streamId: 0)
            batched = try a.sampleBatch(100)
            XCTAssertEqual(a.step, 100)
            a.close()
        }
        do {
            let b = try Wccs(weights: weights, L: 3, betaQ: 0, alphaQ: 0,
                             R: 1000, seed: 42, streamId: 0)
            for _ in 0..<100 { singles.append(try b.sample()) }
            b.close()
        }
        XCTAssertEqual(batched, singles)
        XCTAssertEqual(Self.digest(batched), Self.expected)
    }

    func testStrictCooldownHasNoConsecutiveRepeats() throws {
        let c = try Wccs(n: 10, L: 1, betaQ: 0, alphaQ: 0,
                         R: 1000, seed: 7, streamId: 1)
        var prev = try c.sample()
        for _ in 1..<200 {
            let cur = try c.sample()
            XCTAssertNotEqual(cur, prev)
            prev = cur
        }
        c.close()
    }

    func testCloseIsIdempotentAndRejectsFurtherUse() throws {
        let c = try Wccs(n: 10, L: 3, R: 1000, seed: 42)
        _ = try c.sample()
        c.close()
        c.close()
        XCTAssertThrowsError(try c.sample()) { error in
            XCTAssertEqual(error as? WccsError, WccsError.closed)
        }
    }

    func testErrorMappingAndAbi() {
        XCTAssertEqual(Wccs.abiVersion(), 1)
        XCTAssertEqual(Wccs.errorString(0), "OK")
    }

    func testStreamConflictDetectorIsOptIn() throws {
        let previous = Wccs.setStreamCheck(2)
        defer { Wccs.setStreamCheck(previous) }
        let weights = [UInt64](repeating: 1, count: 10)
        let first = try Wccs(weights: weights, L: 3, R: 1000, seed: 42)
        defer { first.close() }
        XCTAssertThrowsError(try Wccs(weights: weights, L: 3, R: 1000, seed: 42)) { error in
            guard let werr = error as? WccsError,
                  case .core(let code) = werr else {
                return XCTFail("expected WccsError.core")
            }
            XCTAssertEqual(code, Wccs.E_STREAM_CONFLICT)
        }
    }
}
