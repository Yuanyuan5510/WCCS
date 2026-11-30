// WCCS Swift binding for iOS / macOS.
// SPDX-License-Identifier: Apache-2.0
//
// Thin wrapper only: handle ownership, parameter marshalling and
// error-to-exception mapping. All sampling logic and the PCG64 RNG live in
// the C core (wccs_new_default). Swift never generates a random index.
import Foundation
import WccsC

public enum WccsError: Error, Equatable {
    case core(code: Int32)
    case closed
    case invalidArgument
}

/// Owns one opaque `wccs_ctx`. A single instance is not thread-safe; use one
/// instance and one `streamId` per thread. `deinit` frees the C handle, and
/// `close()` is provided for explicit, deterministic lifetime management.
public final class Wccs {
    public static let OK: Int32 = 0
    public static let E_INVAL: Int32 = 1
    public static let E_NOMEM: Int32 = 2
    public static let E_OVERFLOW: Int32 = 3
    public static let E_EMPTY: Int32 = 4
    public static let E_NULL: Int32 = 5
    public static let E_STATE: Int32 = 6
    public static let E_STREAM_CONFLICT: Int32 = 7

    private var handle: OpaquePointer?
    private var isClosed = false

    public init(weights: [UInt64], L: Int32 = 0, betaQ: UInt64 = 0,
                alphaQ: UInt64 = 0, R: Int32 = 1, seed: UInt64 = 0,
                streamId: UInt64 = 0) throws {
        guard !weights.isEmpty, weights.count <= Int(Int32.max) else {
            throw WccsError.invalidArgument
        }
        var err: Int32 = 0
        let h = weights.withUnsafeBufferPointer { buf -> OpaquePointer? in
            wccs_new_default(Int32(weights.count), buf.baseAddress, L, betaQ,
                             alphaQ, R, seed, streamId, &err)
        }
        guard let h, err == Wccs.OK else {
            if let h { wccs_free(h) }
            throw WccsError.core(code: err != 0 ? err : Wccs.E_NOMEM)
        }
        self.handle = h
    }

    /// Uniform weights of length `n`.
    public convenience init(n: Int, L: Int32 = 0, betaQ: UInt64 = 0,
                            alphaQ: UInt64 = 0, R: Int32 = 1,
                            seed: UInt64 = 0, streamId: UInt64 = 0) throws {
        try self.init(weights: [UInt64](repeating: 1, count: n), L: L,
                      betaQ: betaQ, alphaQ: alphaQ, R: R,
                      seed: seed, streamId: streamId)
    }

    deinit { close() }

    /// Explicit release. Idempotent; the handle is never left to GC.
    public func close() {
        guard !isClosed else { return }
        isClosed = true
        if let h = handle {
            wccs_free(h)
            handle = nil
        }
    }

    private func liveHandle() throws -> OpaquePointer {
        guard let h = handle, !isClosed else { throw WccsError.closed }
        return h
    }

    public func sample() throws -> Int32 {
        let h = try liveHandle()
        var err: Int32 = 0
        let idx = wccs_sample(h, &err)
        if err != Wccs.OK { throw WccsError.core(code: err) }
        return idx
    }

    /// One C ABI boundary crossing for `count` core draws (1.0.3).
    /// The result is bit-identical to `count` separate `sample()` calls.
    @discardableResult
    public func sampleBatch(_ count: Int) throws -> [Int32] {
        let h = try liveHandle()
        guard count > 0 else { return [] }
        var out = [Int32](repeating: 0, count: count)
        var err: Int32 = 0
        let done = wccs_sample_batch(h, &out, Int32(count), &err)
        if err != Wccs.OK { throw WccsError.core(code: err) }
        return Array(out.prefix(Int(done)))
    }

    public var step: UInt64 { handle.map { wccs_step($0) } ?? 0 }
    public var total: UInt64 { handle.map { wccs_total($0) } ?? 0 }

    public static var abiVersion: Int32 { wccs_abi_version() }

    public static func errorString(_ code: Int32) -> String {
        guard let p = wccs_error_string(code) else { return "unknown error" }
        return String(cString: p)
    }

    /// 0 = off (default), 1 = warn, 2 = reject duplicate live keys.
    @discardableResult
    public static func setStreamCheck(_ mode: Int32) -> Int32 {
        wccs_stream_check(mode)
    }

    public static func streamCheckMode() -> Int32 { wccs_stream_check_mode() }
}
