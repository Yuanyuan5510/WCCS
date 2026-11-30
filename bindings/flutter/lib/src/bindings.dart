// WCCS dart:ffi bindings.
// SPDX-License-Identifier: Apache-2.0
//
// Generated-style snapshot of include/wccs.h. Regenerate with:
//   dart run ffigen --config ffigen.yaml
// after an ABI change (ABI 1 is append-only). The runtime behaviour is
// verified by test/wccs_test.dart against the pinned C vector.
import 'dart:ffi' as ffi;
import 'dart:io' show Platform;

typedef _NewDefaultC = ffi.Pointer<ffi.Void> Function(
    ffi.Int32 n, ffi.Pointer<ffi.Uint64> w, ffi.Int32 L,
    ffi.Uint64 betaQ, ffi.Uint64 alphaQ, ffi.Int32 R,
    ffi.Uint64 seed, ffi.Uint64 streamId, ffi.Pointer<ffi.Int32> err);
typedef _NewDefaultDart = ffi.Pointer<ffi.Void> Function(
    int n, ffi.Pointer<ffi.Uint64> w, int L,
    int betaQ, int alphaQ, int R,
    int seed, int streamId, ffi.Pointer<ffi.Int32> err);

typedef _SampleC = ffi.Int32 Function(
    ffi.Pointer<ffi.Void> c, ffi.Pointer<ffi.Int32> err);
typedef _SampleDart = int Function(ffi.Pointer<ffi.Void> c,
    ffi.Pointer<ffi.Int32> err);

typedef _SampleBatchC = ffi.Int32 Function(ffi.Pointer<ffi.Void> c,
    ffi.Pointer<ffi.Int32> out, ffi.Int32 count, ffi.Pointer<ffi.Int32> err);
typedef _SampleBatchDart = int Function(ffi.Pointer<ffi.Void> c,
    ffi.Pointer<ffi.Int32> out, int count, ffi.Pointer<ffi.Int32> err);

typedef _FreeC = ffi.Void Function(ffi.Pointer<ffi.Void> c);
typedef _FreeDart = void Function(ffi.Pointer<ffi.Void> c);

typedef _AbiVersionC = ffi.Int32 Function();
typedef _AbiVersionDart = int Function();

typedef _ErrorStringC = ffi.Pointer<ffi.Char> Function(ffi.Int32 code);
typedef _ErrorStringDart = ffi.Pointer<ffi.Char> Function(int code);

typedef _StepC = ffi.Uint64 Function(ffi.Pointer<ffi.Void> c);
typedef _StepDart = int Function(ffi.Pointer<ffi.Void> c);

typedef _StreamCheckC = ffi.Int32 Function(ffi.Int32 mode);
typedef _StreamCheckDart = int Function(int mode);

typedef _StreamCheckModeC = ffi.Int32 Function();
typedef _StreamCheckModeDart = int Function();

ffi.DynamicLibrary _openLibrary() {
  final env = Platform.environment['WCCS_LIBRARY_PATH'];
  if (env != null && env.isNotEmpty) return ffi.DynamicLibrary.open(env);
  if (Platform.isAndroid || Platform.isLinux) {
    return ffi.DynamicLibrary.open('libwccs.so');
  }
  if (Platform.isWindows) return ffi.DynamicLibrary.open('wccs.dll');
  if (Platform.isMacOS) return ffi.DynamicLibrary.open('libwccs.dylib');
  // iOS: the C core is statically linked into the app image.
  return ffi.DynamicLibrary.process();
}

final class WccsBindings {
  WccsBindings([ffi.DynamicLibrary? library])
      : _lib = library ?? _openLibrary() {
    newDefault = _lib.lookupFunction<_NewDefaultC, _NewDefaultDart>(
        'wccs_new_default');
    sample = _lib.lookupFunction<_SampleC, _SampleDart>('wccs_sample');
    sampleBatch = _lib.lookupFunction<_SampleBatchC, _SampleBatchDart>(
        'wccs_sample_batch');
    free = _lib.lookupFunction<_FreeC, _FreeDart>('wccs_free');
    abiVersion = _lib.lookupFunction<_AbiVersionC, _AbiVersionDart>(
        'wccs_abi_version');
    errorString = _lib.lookupFunction<_ErrorStringC, _ErrorStringDart>(
        'wccs_error_string');
    step = _lib.lookupFunction<_StepC, _StepDart>('wccs_step');
    total = _lib.lookupFunction<_StepC, _StepDart>('wccs_total');
    streamCheck = _lib.lookupFunction<_StreamCheckC, _StreamCheckDart>(
        'wccs_stream_check');
    streamCheckMode = _lib.lookupFunction<_StreamCheckModeC, _StreamCheckModeDart>(
        'wccs_stream_check_mode');
  }

  final ffi.DynamicLibrary _lib;

  late final _NewDefaultDart newDefault;
  late final _SampleDart sample;
  late final _SampleBatchDart sampleBatch;
  late final _FreeDart free;
  late final _AbiVersionDart abiVersion;
  late final _ErrorStringDart errorString;
  late final _StepDart step;
  late final _StepDart total;
  late final _StreamCheckDart streamCheck;
  late final _StreamCheckModeDart streamCheckMode;
}
