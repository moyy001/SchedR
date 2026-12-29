import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:secure_store/secure_store.dart';
import 'package:pickup_app/platform/connectors/progressive_orders.dart';
import 'package:pickup_app/platform/storage/platform_auth_store.dart';
import 'package:pickup_app/platform/sync/sync_history_manager.dart';
import 'package:pickup_app/ui/providers/pickup_point_alias_provider.dart';
import 'package:hive/hive.dart';
import 'package:pickup_app/campus/campus_data.dart';
import 'package:pickup_app/core/parser/taobao_trace_parser.dart';
import 'package:pickup_app/platform/connectors/concurrent_order_feed.dart';
import 'package:pickup_app/platform/connectors/connector_manager.dart';
import 'package:pickup_app/platform/connectors/platform_connector.dart';
import 'package:pickup_app/platform/connectors/recent_order_feed.dart';
import 'package:pickup_app/platform/connectors/sync_optimizer.dart';
import 'package:pickup_app/platform/connectors/taobao_connector.dart';
import 'package:pickup_app/platform/storage/parcel_scope.dart';
import 'package:pickup_app/platform/storage/hive_adapters.dart';
import 'package:pickup_app/platform/storage/hive_package.dart';
import 'package:pickup_app/platform/storage/pickup_point_alias_store.dart';
import 'package:pickup_app/ui/providers/package_provider.dart';

Map<String, dynamic> row(int id, String text) => {
      'id': id,
      'statusInfo': {'text': text},
      'subOrders': [
        {
          'itemInfo': {'title': '测试商品', 'pic': '//example.invalid/item.png'}
        }
      ],
    };
RecentOrderPage? page(List<dynamic> rows, {bool more = false}) =>
    RecentOrderPage.parse({
      'data': {
        'data': {'mainOrders': rows, 'hasNext': more}
      }
    }, 1);
RecentOrder order(String text) => page([row(10001, text)])!.orders.single;

class FakeFeed extends PlatformConnector {
  FakeFeed(this.stream, {this.hangOnCancel = false});
  final Stream<Package> stream;
  final bool hangOnCancel;
  bool cancelled = false;
  @override
  String get displayName => 'offline';
  @override
  String get platformId => 'taobao';
  @override
  Future<bool> isAuthenticated() async => true;
  @override
  Stream<Package> streamSync() => stream;
  @override
  Future<void> cancelSync() async {
    cancelled = true;
    if (hangOnCancel) await Completer<void>().future;
  }

  @override
  bool get lastSyncSucceeded => false;
}

void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  test(
      'a shipped order without a logistics button is visible before a carrier responds',
      () {
    final recent = order('卖家已发货');
    expect(recent.hasLogistics, isFalse);
    final p = recent.preview([])!;
    expect(p.status, PackageStatus.transit);
    expect(p.id, 'TB_10001');
    expect(p.goodsName, '测试商品');
    expect(p.goodsImageUrl, 'https://example.invalid/item.png');
    expect(p.trackingNumber, isEmpty);
    expect(campusItem(p, 'transit')['orderNo'], '10001');
    expect(campusItem(p, 'transit')['tracking'], isEmpty);
    expect(campusTracks(p), isEmpty);
  });
  test('a real fourth page remains visible beyond the old three page cap',
      () async {
    final batches = await recentOrderPages(
        (pageNo) async => page([row(50010 + pageNo, '运输中')], more: pageNo < 4),
        cancelled: () => false).toList();
    expect(batches.expand((batch) => batch).last.orderId, '50014');
  });
  test('new dispatched/in-delivery wording belongs in transit', () {
    expect(order('包裹已寄出').active, PackageStatus.transit);
    expect(order('快递员派件中').active, PackageStatus.delivering);
  });
  test('pending, transit and delivery remain distinct', () {
    for (final s in ['待发货', '买家已付款', '等待卖家发货']) {
      expect(order(s).active, PackageStatus.pendingShipment, reason: s);
    }
    for (final s in ['待收货', '等待买家确认收货', '已揽收', '运输中']) {
      expect(order(s).active, PackageStatus.transit, reason: s);
    }
    for (final s in ['派送中', '正在派送', '配送中']) {
      expect(order(s).active, PackageStatus.delivering, reason: s);
    }
  });
  test(
      'completed, unknown, cancelled, virtual and unpaid rows never invent transit',
      () {
    for (final s in ['交易成功', '已签收', '待取件', '已送达', '其他状态', '已签收，待收货']) {
      expect(order(s).preview([]), isNull, reason: s);
    }
    for (final s in ['已关闭', '已退款', '未付款', '待付款', '订单取消', '已拒收', '待支付']) {
      expect(page([row(10001, s)])!.orders, isEmpty);
    }
    expect(
        page([
          null,
          {},
          'x',
          row(10002, '待收货')..['bizType'] = 5000,
          row(10003, '已付款')..['isVirtual'] = true,
          row(10004, '已发货')..['id'] = 'invalid'
        ])!
            .orders,
        isEmpty);
  });
  test(
      'adapts to JSONP with a semicolon, map result and escaped result; no arbitrary content',
      () {
    final payload = {
      'mainOrders': [
        row(10001, '派送中')
          ..['operations'] = [
            {'text': '物流详情'}
          ]
      ]
    };
    final variants = [
      {'data': payload},
      {
        'data': {'result': payload}
      },
      {
        'data': {'result': jsonEncode(payload)}
      },
      {
        'data': {
          'result': {'data': payload}
        }
      },
      {
        'data': {
          'data': {'result': payload}
        }
      },
      payload,
    ];
    for (final raw in variants) {
      final body = TaobaoH5Connector.stripJsonp('cb1(${jsonEncode(raw)});');
      final batch = RecentOrderPage.parse(jsonDecode(body), 1)!;
      expect(batch.orders.single.hasLogistics, isTrue);
      expect(batch.orders.single.active, PackageStatus.delivering);
    }
    expect(
        TaobaoTraceParser.orderHasLogistics({
          'operations': [
            {'id': 'viewLogistic', 'disabled': true}
          ]
        }),
        isFalse);
    expect(
        TaobaoTraceParser.orderHasLogistics({
          'statusInfo': {
            'operations': [
              {'id': 'viewLogistic'}
            ]
          }
        }),
        isTrue);
    expect(
        TaobaoTraceParser.orderHasLogistics({
          'subOrders': [
            {
              'statusInfo': {
                'operations': [
                  {'text': '跟踪物流'}
                ]
              }
            }
          ]
        }),
        isTrue);
    expect(
        RecentOrderPage.parse({
          'ret': ['FAIL'],
          'data': payload
        }, 1),
        isNull);
    expect(
        RecentOrderPage.parse({
          'data': {'result': 'unavailable'}
        }, 1),
        isNull);
    expect(
        RecentOrderPage.parse({
          'data': {'mainOrders': []}
        }, 1)!
            .orders,
        isEmpty);
  });
  test(
      'newest orders survive overlap, duplicate responses and an explicit last page',
      () async {
    final calls = <int>[];
    final pages = await recentOrderPages((n) async {
      calls.add(n);
      return n == 1
          ? page([row(10001, '待收货')], more: true)
          : page([row(10001, '运输中'), row(10002, '待收货')], more: true);
    }, cancelled: () => false, limit: 7)
        .toList();
    expect(calls, [1, 2, 3]);
    expect(pages.expand((p) => p).map((o) => o.orderId), ['10001', '10002']);
    expect(
        RecentOrderPage.parse({
          'data': {
            'mainOrders': [],
            'pageInfo': {'totalPage': 4}
          }
        }, 1)!
            .more,
        isTrue);
    expect(
        RecentOrderPage.parse({
          'data': {
            'mainOrders': [],
            'pageInfo': {'totalPage': 4}
          }
        }, 4)!
            .more,
        isFalse);
  });
  test(
      'pagination is bounded, cancellable and never drops prior results on error',
      () async {
    final batches = await recentOrderPages(
        (n) async => page([row(11000 + n, '待收货')], more: true),
        cancelled: () => false).toList();
    expect(batches.length, foregroundOrderPages);
    expect(batches.length, 12);
    var stopped = false;
    expect(
        await recentOrderPages((n) async {
          stopped = true;
          return page([row(11001, '待收货')]);
        }, cancelled: () => stopped).toList(),
        isEmpty);
    final results = <String>[];
    final feed = recentOrderPages(
        (n) async => n == 1 ? page([row(11002, '待收货')], more: true) : null,
        cancelled: () => false);
    await expectLater(feed.forEach((p) => results.add(p.single.orderId)),
        throwsFormatException);
    expect(results, ['11002']);
  });
  test('a late station or slow orders cannot block the other feed', () async {
    for (final stationFirst in [true, false]) {
      final a = StreamController<String>(), b = StreamController<String>();
      final got = StreamIterator(concurrentOrderFeed(a.stream, b.stream));
      final first = got.moveNext();
      (stationFirst ? b : a).add('first');
      expect(await first.timeout(const Duration(seconds: 1)), isTrue);
      expect(got.current, 'first');
      (stationFirst ? a : b).add('second');
      expect(await got.moveNext(), isTrue);
      expect(got.current, 'second');
      final done = got.moveNext();
      await Future.wait([a.close(), b.close()]);
      expect(await done, isFalse);
    }
  });
  test(
      'preview cannot regress a delivery, arrival, completion or manual pickup',
      () {
    final next = order('待收货');
    final old = order('待发货').preview([])!;
    expect(next.preview([old])!.status, PackageStatus.transit);
    expect(next.preview([old.copyWith(pickupCode: 'DEMO-1')]), isNull);
    expect(next.preview([old.copyWith(pickedUpAt: DateTime(2026))]), isNull);
    for (final status in PackageStatus.values
        .where((s) => s != PackageStatus.pendingShipment)) {
      expect(next.preview([old.copyWith(status: status)]), isNull);
    }
    expect(SyncOptimizer.shouldSkipDetailFetch(localPackage: next.preview([])),
        isFalse);
    expect(
        SyncOptimizer.shouldSkipDetailFetch(
            localPackage: old.copyWith(status: PackageStatus.pickedUp),
            force: true),
        isTrue);
  });
  test(
      'legacy ids, synthetic keys and masked numbers are not offered as tracking numbers',
      () {
    final p = order('已发货').preview([])!;
    expect(campusTracking(p.copyWith(trackingNumber: '10001')), isEmpty);
    expect(campusTracking(p.copyWith(trackingNumber: 'YT**123')), isEmpty);
    final jd = p.copyWith(
        id: 'JD_xabcdef123456',
        platform: 'jd',
        trackingNumber: 'xabcdef123456');
    expect(campusTracking(jd), isEmpty);
    expect(campusOrder(jd), isNull);
    final cn = p.copyWith(
        id: 'CN_12345678', platform: 'cainiao', trackingNumber: '12345678');
    expect(campusTracking(cn), '12345678');
    expect(campusOrder(cn), isNull);
    expect(campusTracking(p.copyWith(trackingNumber: 'TEST10001000')),
        'TEST10001000');
  });
  test('one short page with unknown pageInfo does not suppress the next one',
      () async {
    final result = await recentOrderPages(
        (n) async => RecentOrderPage.parse({
              'data': {
                'mainOrders': n == 1 ? [row(33333, '已寄出')] : [row(33334, '已发出')]
              },
            }, n),
        cancelled: () => false).toList();
    expect(result.map((b) => b.single.orderId), ['33333', '33334']);
    expect(
        RecentOrderPage.parse({
          'data': {
            'mainOrders': [{}]
          }
        }, 1),
        isNull);
  });

  test(
      'only exact terminal evidence wins; repeats and partial refunds do not close orders',
      () async {
    final observed = <String, OrderResolution>{};
    var pages = 0;
    final result = await recentOrderPages((n) async {
      pages++;
      if (n == 1) {
        return page([row(10001, '已发货'), row(10002, '已取消'), row(10003, '退款成功')],
            more: true);
      }
      return page(
          [row(10001, '交易关闭'), row(10004, '买家已确认收货'), row(10005, '部分退款 · 待收货')],
          more: true);
    }, cancelled: () => false, onResolutions: observed.addAll)
        .toList();
    expect(result.expand((l) => l).map((o) => o.orderId), contains('10005'));
    expect(observed, {
      '10002': OrderResolution.withdrawn,
      '10003': OrderResolution.withdrawn,
      '10004': OrderResolution.delivered
    });
    expect(pages, 3);
    for (final s in [
      '申请退款',
      '退款处理中',
      '部分退款成功',
      '退款关闭',
      '快递柜签收',
      '驿站代签',
      '未签收',
      '未取件',
      '待评价',
      '订单已取消退款申请',
      '已签收，待取件'
    ]) {
      expect(orderResolution(s), isNull, reason: s);
    }
  });

  test(
      'the first active detail streams while page 2 is outstanding; later failure keeps it',
      () async {
    const row = RecentOrder('10001', 'demo', '', true, PackageStatus.transit);
    final gate = Completer<void>();
    Stream<List<RecentOrder>> pages() async* {
      yield [row];
      await gate.future;
      throw const FormatException('fake page denied');
    }

    var failed = 0;
    final received = <String>[];
    final stream = progressiveOrders<String>(
        pages: pages(),
        cancelled: () => false,
        shouldFetch: (_) => true,
        fetch: (_) async => 'route',
        listIncomplete: () {
          failed++;
        });
    await for (final item in stream.timeout(const Duration(seconds: 2))) {
      received.add(item.preview ? 'card' : item.detail!);
      if (!item.preview) gate.complete();
    }
    expect(received, ['card', 'route']);
    expect(failed, 1);
  });
  test(
      'bounded, independent lookups: a missing route cannot starve active rows',
      () async {
    var running = 0, peak = 0;
    final rows = List.generate(
        12,
        (i) => RecentOrder('${30000 + i}', '', '', true,
            i < 6 ? null : PackageStatus.transit));
    final result = await progressiveOrders<String>(
      pages: Stream.value(rows),
      cancelled: () => false,
      shouldFetch: (_) => true,
      fetch: (o) async {
        running++;
        if (running > peak) peak = running;
        await Future<void>.delayed(const Duration(milliseconds: 2));
        running--;
        if (o.orderId == '30006') throw const FormatException();
        return o.orderId;
      },
      listIncomplete: () => fail('no page errors'),
      historyLimit: 2,
    ).toList();
    final details = result.where((e) => !e.preview).toList();
    expect(peak, 3);
    expect(result.where((e) => e.preview), hasLength(12));
    expect(details, hasLength(8));
    expect(details.where((e) => e.detail == null), hasLength(1));
    expect(details.take(6).every((e) => e.order.active != null), isTrue);
  });
  group('offline connector to Hive to campus board', () {
    late Directory folder;
    late ProviderContainer ref;
    late Map<String, int> grants;
    ProviderContainer session() => ProviderContainer(overrides: [
          scopeReaderProvider.overrideWithValue(() => ParcelScope(grants)),
        ]);
    setUpAll(() async {
      final build = Directory('build')..createSync(recursive: true);
      folder = build.createTempSync('order-board-test-');
      Hive.init(folder.path);
      Hive.registerAdapter(PackageStatusAdapter());
      Hive.registerAdapter(UrgencyLevelAdapter());
      Hive.registerAdapter(CourierTypeAdapter());
      Hive.registerAdapter(HivePackageAdapter());
      await Hive.openBox<HivePackage>(kPackagesBox);
      await Hive.openBox(kPickupPointAliasesBox);
    });
    setUp(() async {
      await Hive.box<HivePackage>(kPackagesBox).clear();
      grants = {'taobao': 101, 'jd': 201, 'pdd': 301};
      ref = session();
    });
    tearDown(() => ref.dispose());
    tearDownAll(() async {
      await Hive.close();
      if (folder.parent.resolveSymbolicLinksSync() ==
              Directory('build').resolveSymbolicLinksSync() &&
          folder.uri.pathSegments
              .where((part) => part.startsWith('order-board-test-'))
              .isNotEmpty) {
        await folder.delete(recursive: true);
      }
    });
    test('unowned previous installation cards stay off the signed-out board',
        () async {
      grants = {};
      final old = order('运输中').preview([])!;
      await Hive.box<HivePackage>(kPackagesBox)
          .put(old.id, HivePackage.fromPackage(old));
      expect(campusCards(ref), isEmpty);
    });
    test(
        'rotating a Taobao grant drops both Cainiao and Taobao, not JD, also after restart',
        () async {
      final repo = ref.read(packageListProvider.notifier);
      final p = order('已发货').preview([])!;
      repo.addPackage(p);
      repo.addPackage(p.copyWith(
          platform: 'cainiao', id: 'CN_A', trackingNumber: 'ABC123456'));
      repo.addPackage(p.copyWith(
          platform: 'jd', id: 'JD_90001', trackingNumber: 'ABC123456'));
      expect(campusCards(ref), hasLength(3));
      final former = repo.actionKey(p)!;
      expect(repo.resolveAction(former)?.id, p.id);
      grants['taobao'] = 102;
      repo.refreshScope();
      expect(campusCards(ref).single['id'], 'JD_90001');
      repo.addPackage(p.copyWith(goodsName: 'new grant'));
      expect(repo.resolveAction(former), isNull);
      expect(campusCards(ref, scoped: true).map((r) => r['id']),
          isNot(contains(former)));
      final reload = session();
      try {
        expect(campusCards(reload), hasLength(2));
        expect(
            reload
                .read(packageListProvider)
                .singleWhere((x) => x.id == p.id)
                .goodsName,
            'new grant');
      } finally {
        reload.dispose();
      }
      grants.remove('taobao');
      repo.refreshScope();
      repo.addPackage(p);
      expect(campusCards(ref).single['id'], 'JD_90001');
    });
    test('cancel and sign never remove valid station codes or a manual action',
        () async {
      final repo = ref.read(packageListProvider.notifier);
      final p = order('待发货').preview([])!;
      repo.addPackage(p);
      repo.addPackage(
          p.copyWith(id: 'TB_10002', status: PackageStatus.transit));
      repo.addPackage(p.copyWith(
          id: 'TB_10003',
          status: PackageStatus.arrived,
          pickupCode: 'S-01-04'));
      repo.addPackage(p.copyWith(id: 'TB_10004'));
      repo.markPickedUp('TB_10004');
      repo.reconcileTaobao({
        '10001': OrderResolution.withdrawn,
        '10002': OrderResolution.delivered,
        '10003': OrderResolution.delivered,
        '10004': OrderResolution.withdrawn
      });
      expect(campusCards(ref).where((item) => item['segment'] == 'finished'),
          hasLength(2));
      expect(
          campusCards(ref)
              .singleWhere((item) => item['id'] == 'TB_10003')['code'],
          'S-01-04');
      expect(campusCards(ref), hasLength(3));
      final cold = session();
      try {
        expect(campusCards(cold), hasLength(3));
        expect(campusCards(cold).where((item) => item['segment'] == 'finished'),
            hasLength(2));
      } finally {
        cold.dispose();
      }
      repo.addPackage(p);
      expect(campusCards(ref), hasLength(4),
          reason: 'no permanent blacklist for a cancelled order');
    });
    test(
        'real auth events invalidate cards, aliases, prior sync time, exclusions and late work',
        () async {
      final messenger =
          TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(
          secureStoreChannel, (call) async => 'test-only-storage');
      await PlatformAuthStore.initialize();
      await SyncHistoryManager.initialize();
      final auth = PlatformAuthStore();
      final independent = ProviderContainer();
      try {
        final repo = independent.read(packageListProvider.notifier);
        await auth.saveCookies('taobao', 'test-session-one');
        final old = auth.getBoundTime('taobao');
        expect(old, isNotNull);
        final p = order('待收货').preview([])!;
        repo.addPackage(p);
        await independent
            .read(pickupPointAliasesProvider.notifier)
            .setAlias('Station A', 'Station B');
        final history = SyncHistoryManager();
        await history.recordPlatformSync('taobao');
        expect(history.getPlatformLastSync('taobao'), isNotNull);
        auth.addToBlacklist('TB_77777');
        expect(auth.isBlacklisted('TB_77777'), isTrue);
        await auth.refreshCookiesInPlace('taobao', 'renewed-same-grant');
        expect(old, auth.getBoundTime('taobao'));
        expect(campusCards(independent), hasLength(1));
        final stream = StreamController<Package>();
        final started = Completer<void>();
        stream.onListen = started.complete;
        final task = independent
            .read(connectorManagerProvider)
            .syncWithConnectors([FakeFeed(stream.stream)]);
        await started.future;
        await auth.saveCookies('taobao', 'test-session-two');
        expect(campusCards(independent), isEmpty);
        expect(independent.read(pickupPointAliasesProvider), isEmpty);
        expect(auth.isBlacklisted('TB_77777'), isFalse);
        expect(history.getPlatformLastSync('taobao'), isNull);
        stream.add(p);
        await stream.close();
        expect(await task, 0);
        await PlatformAuthStore.inGrant('taobao', old, () async {
          await auth.setExpired('taobao', true);
          await auth.refreshCookiesInPlace('taobao', 'test-retired');
        });
        expect(auth.isExpired('taobao'), isFalse);
        expect(auth.getCookies('taobao'), 'test-session-two');
        expect(campusCards(independent), isEmpty);
        repo.addPackage(p);
        expect(campusCards(independent), hasLength(1));
        await auth.unbind('taobao');
        expect(campusCards(independent), isEmpty);
        expect(auth.getCookies('taobao'), isNull);
        expect(Hive.box(kPlatformAuthBox).get('taobao_cookies'), isNull);
      } finally {
        independent.dispose();
        messenger.setMockMethodCallHandler(secureStoreChannel, null);
      }
    });
    test('preview and detail enrich one order, including across a cold load',
        () async {
      final p = order('卖家已发货').preview([])!;
      final detail = p.copyWith(
          trackingNumber: 'TEST88001122', status: PackageStatus.delivering);
      final leg = FakeFeed(Stream.fromIterable([p, detail]));
      final manager = ref.read(connectorManagerProvider);
      expect(await manager.syncWithConnectors([leg], force: true), 1);
      expect(ref.read(packageListProvider), hasLength(1));
      expect(campusCards(ref).single['tracking'], 'TEST88001122');
      expect(campusCards(ref).single['status'], 'delivering');
      expect(campusCards(ref).single['segment'], 'transit');
      expect(Hive.box<HivePackage>(kPackagesBox).length, 1);
      final cold = session();
      try {
        expect(campusCards(cold).single['tracking'], 'TEST88001122');
      } finally {
        cold.dispose();
      }
    });
    test(
        'timeout retains earlier orders but does not accept late rows from a previous refresh',
        () async {
      final ctrl = StreamController<Package>();
      final leg = FakeFeed(ctrl.stream);
      final p = order('运输中').preview([])!;
      ctrl.add(p);
      final manager = ref.read(connectorManagerProvider);
      expect(
          await manager.syncWithConnectors([leg],
              force: true,
              perPlatformTimeout: const Duration(milliseconds: 40)),
          1);
      expect(leg.cancelled, isTrue);
      expect(manager.lastIssue, isNotNull);
      ctrl.add(p.copyWith(id: 'TB_99999'));
      await ctrl.close();
      expect(campusCards(ref).single['id'], p.id);
      expect(ref.read(syncStateProvider), isFalse);
    });
    test('a connector whose cancel hook hangs cannot leave sync loading forever',
        () async {
      final ctrl = StreamController<Package>();
      final leg = FakeFeed(ctrl.stream, hangOnCancel: true);
      final p = order('运输中').preview([])!;
      ctrl.add(p);
      final manager = ref.read(connectorManagerProvider);
      final result = await manager
          .syncWithConnectors([leg],
              force: true,
              perPlatformTimeout: const Duration(milliseconds: 20))
          .timeout(const Duration(seconds: 4));
      expect(result, 1);
      expect(leg.cancelled, isTrue);
      expect(ref.read(syncStateProvider), isFalse);
      await ctrl.close();
    });
  });
}
