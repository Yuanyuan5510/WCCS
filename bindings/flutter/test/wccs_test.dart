// WCCS Flutter FFI plugin — fixed vector and lifecycle tests.
// SPDX-License-Identifier: Apache-2.0
//
// Runs on the host Dart VM. Point WCCS_LIBRARY_PATH at a host build of the C
// core before running:  dart test   /   flutter test
import 'package:crypto/crypto.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:wccs/wccs.dart';

const String expected =
    '30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68';

String digest(List<int> indices) => sha256.convert(indices).toString();

void main() {
  test('fixed vector matches the C reference', () {
    final c = Wccs.uniform(10, L: 3, R: 1000, seed: 42, streamId: 0);
    try {
      final seq = <int>[];
      for (var i = 0; i < 100; i++) {
        seq.add(c.sample());
      }
      expect(c.step, 100);
      expect(digest(seq), expected);
    } finally {
      c.dispose();
    }
  });

  test('sampleBatch equals repeated sample calls', () {
    final a = Wccs.uniform(10, L: 3, R: 1000, seed: 42);
    final batch = a.sampleBatch(100);
    a.dispose();

    final b = Wccs.uniform(10, L: 3, R: 1000, seed: 42);
    final singles = <int>[for (var i = 0; i < 100; i++) b.sample()];
    b.dispose();

    expect(batch, singles);
    expect(digest(batch), expected);
  });

  test('L=1 forbids consecutive repeats', () {
    final c = Wccs.uniform(10, L: 1, R: 1000, seed: 7, streamId: 1);
    try {
      var prev = c.sample();
      for (var i = 1; i < 200; i++) {
        final cur = c.sample();
        expect(cur, isNot(prev));
        prev = cur;
      }
    } finally {
      c.dispose();
    }
  });

  test('abi and error mapping', () {
    expect(Wccs.abiVersion, 1);
    expect(Wccs.errorString(0), 'OK');
    expect(WccsException(7).message, contains('duplicate'));
  });

  test('dispose is idempotent and rejects further use', () {
    final c = Wccs.uniform(4, L: 1, R: 10, seed: 1);
    c.sample();
    c.dispose();
    c.dispose();
    expect(() => c.sample(), throwsStateError);
  });

  test('stream conflict detector is opt-in', () {
    final previous = Wccs.setStreamCheck(2);
    try {
      final first = Wccs.uniform(10, L: 3, R: 1000, seed: 42);
      expect(() => Wccs.uniform(10, L: 3, R: 1000, seed: 42),
          throwsA(isA<WccsException>()));
      first.dispose();

      final other = Wccs.uniform(10, L: 3, R: 1000, seed: 42, streamId: 1);
      other.dispose();
    } finally {
      Wccs.setStreamCheck(previous);
    }
  });
}
