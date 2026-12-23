import 'dart:async';
import 'package:flutter_test/flutter_test.dart';
import 'package:pickup_app/core/engine/login_session_gate.dart';

// Inert fixtures; this test never opens a browser or reaches a platform.
void main() {
  const sessions = {
    'taobao': 'cookie2=example; unb=example',
    'jd': 'pt_key=example=; pt_pin=example',
    'pdd': 'PDDAccessToken=example',
  };
  Map<String, Object> answer() => {
        'state': 'ok',
        'value': 'fixture',
        'until': DateTime.now().millisecondsSinceEpoch + 30000,
        'mustNotPassThrough': 'not-ui-data',
      };

  for (final entry in sessions.entries) {
    final id = entry.key;
    test('$id: one existing login, one issue, no session in reply', () async {
      var count = 0;
      final reply = await requestBoundIdentity(
        platform: id,
        expectedBinding: 1,
        currentBinding: () => 1,
        currentSession: () => entry.value,
        issue: (fields) async {
          count++;
          if (id == 'jd') {
            expect(fields['pin'], 'example');
            expect(fields['pt_key'], 'example=');
          }
          if (id == 'pdd') expect(fields['PDDAccessToken'], 'example');
          if (id == 'taobao') expect(fields['unb'], 'example');
          return answer();
        },
      );
      expect(count, 1);
      expect(reply.keys, unorderedEquals(['state', 'value', 'until']));
      expect(reply['state'], 'ok');
      expect(reply.toString().contains('example'), isFalse);
    });

    for (final change in ['logout', 'replace', 'rotate']) {
      test('$id: reject delayed response on $change', () async {
        final delayed = Completer<Map<String, Object>>();
        int? active = 1;
        var current = entry.value;
        final pending = requestBoundIdentity(
          platform: id,
          expectedBinding: 1,
          currentBinding: () => active,
          currentSession: () => current,
          issue: (_) => delayed.future,
        );
        if (change == 'logout') active = null;
        if (change == 'replace') active = 2;
        if (change == 'rotate') current = current.replaceAll('example', 'next');
        delayed.complete(answer());
        expect(await pending, {'state': 'changed'});
      });
    }
  }
  test('no unauthenticated request including identifiers without authority', () async {
    var sends = 0;
    for (final pair in [
      ('pdd', 'pdd_user_id=example'),
      ('taobao', 'cookie2=example; cookie1=example'),
      ('jd', 'pt_pin=example'),
      ('unknown', 'unknown=example'),
      ('taobao', sessions['jd']!),
    ]) {
      final response = await requestBoundIdentity(
        platform: pair.$1,
        expectedBinding: 1,
        currentBinding: () => 1,
        currentSession: () => pair.$2,
        issue: (_) async {
          sends++;
          return answer();
        },
      );
      expect(response['state'], isNot('ok'));
    }
    expect(sends, 0);
  });
  test('stale screen never even reads a session', () async {
    final response = await requestBoundIdentity(
      platform: 'jd',
      expectedBinding: 1,
      currentBinding: () => null,
      currentSession: () => fail('unexpected session read'),
      issue: (_) => fail('unexpected RPC'),
    );
    expect(response, {'state': 'changed'});
  });
  test('empty, rejected or expired responses cannot become barcodes', () async {
    for (final item in [
      <String, Object>{},
      {...answer(), 'state': 'verify'},
      {...answer(), 'state': 'activate'},
      {...answer(), 'until': 0},
      {...answer(), 'value': ''},
      null,
    ]) {
      final result = await requestBoundIdentity(
        platform: 'pdd',
        expectedBinding: 1,
        currentBinding: () => 1,
        currentSession: () => 'AccessToken=example',
        issue: (_) async => item,
      );
      expect(result.keys, ['state']);
      expect(result['state'], isNot('ok'));
    }
  });
  test('network exceptions do not escape into the host or revoke login', () async {
    final result = await requestBoundIdentity(
      platform: 'jd',
      expectedBinding: 1,
      currentBinding: () => 1,
      currentSession: () => sessions['jd'],
      issue: (_) async => throw StateError('never-forward'),
    );
    expect(result, {'state': 'failure'});
  });
}
