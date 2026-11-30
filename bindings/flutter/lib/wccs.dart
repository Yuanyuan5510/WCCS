// WCCS Flutter / dart:ffi binding.
// SPDX-License-Identifier: Apache-2.0
//
// Thin wrapper: handle ownership and error mapping only. All sampling and
// the PCG64 RNG live in the C core (wccs_new_default); Dart never generates
// a random index (work1.md §5.1, L2 reproducibility).
import 'dart:ffi' as ffi;

import 'package:ffi/ffi.dart';

import 'src/bindings.dart';

/// A stable WCCS C ABI error code surfaced as a Dart exception.
class WccsException implements Exception {
  WccsException(this.code) : message = messageFor(code);

  final int code;
  final String message;

  static String messageFor(int code) {
    switch (code) {
      case 0:
        return 'OK';
      case 1:
        return 'invalid argument';
      case 2:
        return 'out of memory';
      case 3:
        return 'weight sum overflow';
      case 4:
        return 'all dynamic weights are zero';
      case 5:
        return 'null context';
      case 6:
        return 'internal state error';
      case 7:
        return 'duplicate live (seed, stream_id)';
      default:
        return 'unknown error';
    }
  }

  @override
  String toString() => 'WccsException($code): $message';
}

/// Owns one opaque `wccs_ctx`. Not thread-safe; use one instance and one
/// `streamId` per isolate. Call [dispose] for deterministic release; a
/// `Finalizer` frees the handle if it is garbage collected first.
final class Wccs {
  Wccs({
    required List<int> weights,
    int L = 0,
    int betaQ = 0,
    int alphaQ = 0,
    int R = 1,
    int seed = 0,
    int streamId = 0,
  }) {
    if (weights.isEmpty) {
      throw ArgumentError.value(weights, 'weights', 'must be non-empty');
    }
    _err = calloc<ffi.Int32>();
    _errFinalizer.attach(this, _err, detach: this);

    final w = calloc<ffi.Uint64>(weights.length);
    try {
      for (var i = 0; i < weights.length; i++) {
        w[i] = weights[i];
      }
      _err.value = E_OK;
      final h = _b.newDefault(
          weights.length, w, L, betaQ, alphaQ, R, seed, streamId, _err);
      if (h == ffi.nullptr || _err.value != E_OK) {
        if (h != ffi.nullptr) _b.free(h);
        throw WccsException(_err.value == E_OK ? E_NOMEM : _err.value);
      }
      _handle = h;
      _handleFinalizer.attach(this, h, detach: this);
    } finally {
      calloc.free(w);
    }
  }

  /// Uniform weights of length [n].
  factory Wccs.uniform(int n, {int L = 0, int betaQ = 0, int alphaQ = 0,
      int R = 1, int seed = 0, int streamId = 0}) {
    return Wccs(weights: List<int>.filled(n, 1), L: L, betaQ: betaQ,
        alphaQ: alphaQ, R: R, seed: seed, streamId: streamId);
  }

  static const int E_OK = 0;
  static const int E_INVAL = 1;
  static const int E_NOMEM = 2;
  static const int E_OVERFLOW = 3;
  static const int E_EMPTY = 4;
  static const int E_NULL = 5;
  static const int E_STATE = 6;
  static const int E_STREAM_CONFLICT = 7;

  static final WccsBindings _b = WccsBindings();
  static final Finalizer<ffi.Pointer<ffi.Void>> _handleFinalizer =
      Finalizer<ffi.Pointer<ffi.Void>>((p) => _b.free(p));
  static final Finalizer<ffi.Pointer<ffi.Int32>> _errFinalizer =
      Finalizer<ffi.Pointer<ffi.Int32>>((p) => calloc.free(p));

  late final ffi.Pointer<ffi.Int32> _err;
  ffi.Pointer<ffi.Void>? _handle;
  bool _disposed = false;

  ffi.Pointer<ffi.Void> _requireHandle() {
    final h = _handle;
    if (h == null || _disposed) throw StateError('Wccs already disposed');
    return h;
  }

  /// Draw one index.
  int sample() {
    final h = _requireHandle();
    _err.value = E_OK;
    final idx = _b.sample(h, _err);
    if (_err.value != E_OK) throw WccsException(_err.value);
    return idx;
  }

  /// One FFI boundary crossing for [count] core draws (1.0.3). The result is
  /// bit-identical to [count] separate [sample] calls.
  List<int> sampleBatch(int count) {
    if (count <= 0) return const <int>[];
    final h = _requireHandle();
    final out = calloc<ffi.Int32>(count);
    try {
      _err.value = E_OK;
      final done = _b.sampleBatch(h, out, count, _err);
      if (_err.value != E_OK) throw WccsException(_err.value);
      return List<int>.generate(done, (i) => out[i], growable: false);
    } finally {
      calloc.free(out);
    }
  }

  int get step => _handle == null ? 0 : _b.step(_handle!);
  int get total => _handle == null ? 0 : _b.total(_handle!);

  static int get abiVersion => _b.abiVersion();

  static String errorString(int code) {
    final p = _b.errorString(code);
    return p == ffi.nullptr ? 'unknown error' : p.cast<Utf8>().toDartString();
  }

  /// 0 = off (default), 1 = warn, 2 = reject duplicate live keys.
  static int setStreamCheck(int mode) => _b.streamCheck(mode);
  static int streamCheckMode() => _b.streamCheckMode();

  /// Deterministic release; idempotent.
  void dispose() {
    if (_disposed) return;
    _disposed = true;
    final h = _handle;
    _handle = null;
    if (h != null) {
      _handleFinalizer.detach(this);
      _b.free(h);
    }
    _errFinalizer.detach(this);
    calloc.free(_err);
  }
}
