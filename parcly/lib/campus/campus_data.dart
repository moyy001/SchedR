// SchedR-Pro adaptation of Parcly v1.0.0+21 (GPL-3.0).
// Only the fields required by the native package cards cross this interface.
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/engine/keep_alive_plan.dart';
import '../core/engine/station_grouping.dart';
import '../core/engine/timeline_view.dart';
import '../core/models/keep_alive_state.dart';
import '../core/models/package.dart';
import '../core/models/package_status.dart';
import '../core/models/platform_ids.dart';
import '../platform/connectors/connector_manager.dart';
import '../platform/keep_alive/keep_alive_controller.dart';
import '../platform/storage/platform_auth_store.dart';
import '../platform/sync/sync_history_manager.dart';
import '../ui/providers/package_provider.dart';
import '../ui/providers/pickup_point_alias_provider.dart';
import '../ui/providers/platform_auth_status_provider.dart';

typedef Fields = Map<String, Object?>;

String campusPlatform(Package p) {
  final id = p.platform?.toLowerCase() ?? '';
  if (id == 'cainiao' || id == 'tmall') return 'taobao';
  if (kPlatformIds.contains(id)) return id;
  if (p.id.startsWith('PDD_')) return 'pdd';
  if (p.id.startsWith('JD_')) return 'jd';
  if (p.id.startsWith('TB_') || p.id.startsWith('CN_')) return 'taobao';
  return 'unknown';
}

// Legacy rows sometimes stored an order number or synthetic id as a
// tracking number. Never offer that value for a carrier lookup.
String campusTracking(Package p) {
  final number = p.trackingNumber.trim();
  if (number.isEmpty || number.contains('*')) return '';
  if (!p.id.startsWith('CN_') &&
      (number == p.displayOrderSn.trim() || p.id == 'JD_$number')) {
    return '';
  }
  return number;
}

String? campusOrder(Package p) {
  // A platform must actually supply an order id. Synthetic DOM ids and
  // tracking numbers are not order numbers.
  if (!RegExp(r'^(TB|PDD|JD)_').hasMatch(p.id)) return null;
  final order = p.displayOrderSn.trim();
  return order.isEmpty ||
          (p.id.startsWith('PDD_') &&
              order == p.trackingNumber.trim() &&
              !order.contains('-')) ||
          !RegExp(r'^[0-9][0-9-]{4,39}$').hasMatch(order)
      ? null
      : order;
}

Fields campusItem(Package p, String segment, {String? group}) => {
      'id': p.id,
      'source': campusPlatform(p),
      'segment': segment,
      'status': p.status.name,
      'label': p.status.label,
      'station': group ?? p.stationName,
      'place': p.displayLocation,
      'tracking': campusTracking(p),
      'orderNo': campusOrder(p),
      'code': p.pickupCode,
      'title': (p.goodsName ?? '').trim().isEmpty ? p.description : p.goodsName,
      'image': p.goodsImageUrl,
      'courier': p.courier == CourierType.other && campusTracking(p).isEmpty
          ? ''
          : p.effectiveCourier.displayName,
      'arrived': p.arrivedAt?.millisecondsSinceEpoch,
    };

List<Fields> campusCards(ProviderContainer ref, {bool scoped = false}) {
  final packages = ref.read(packageListProvider.notifier);
  Fields card(Package p, String bucket, {String? group}) => {
        ...campusItem(p, bucket, group: group),
        if (scoped) 'id': packages.actionKey(p),
      };
  return [
    for (final group in ref.read(groupedPendingPackagesProvider))
      for (final p in group.packages) card(p, 'wait', group: group.name),
    for (final p in ref.read(inTransitPackagesProvider)) card(p, 'transit'),
    for (final p in ref.read(completedPackagesProvider)) card(p, 'finished'),
  ];
}

List<Fields> campusTracks(Package p) => [
      for (final node in timelineForDisplay(p.rawTimelineJson))
        {'op': node.tag, 'time': node.time, 'text': node.text},
    ];

Fields _health(KeepAliveSnapshot s) => {
      'enabled': s.enabled,
      'lastCheck': s.lastCheckAt?.millisecondsSinceEpoch,
      'successRate': KeepAliveHistory(s.history).successRate,
      'platforms': [
        for (final p in s.platforms)
          {
            'id': p.platform,
            'enabled': p.enabled,
            'health': p.health,
            'ageDays': p.cookieAge?.inDays,
            'last': p.lastKeepAliveAt?.millisecondsSinceEpoch,
            'next': p.nextKeepAliveAt?.millisecondsSinceEpoch,
            'failures': p.failureCount,
            'hours': p.cookieAge == null
                ? null
                : KeepAlivePlan.calculateInterval(p.cookieAge!).inHours,
          },
      ],
      'recent': [
        for (final r in s.history.take(10))
          {
            'id': r.platform,
            'at': r.time.millisecondsSinceEpoch,
            'outcome': r.skipped
                ? '已跳过'
                : r.success
                    ? '正常'
                    : r.authFailure
                        ? '需重登'
                        : '未成功',
          },
      ],
    };

Fields campusSnapshot(ProviderContainer ref) {
  final store = ref.read(platformAuthStoreProvider);
  final manager = ref.read(connectorManagerProvider);
  final rawNames = ref
      .read(packageListProvider)
      .map(stationLabelOf)
      .where((s) => !isUnknownStationLabel(s))
      .toSet()
      .toList()
    ..sort();
  return {
    'platforms': [
      for (final id in kPlatformIds)
        {
          'id': id,
          'state': ref.read(platformAuthStatusProvider(id)).name,
          'boundAt': store.getBoundTime(id)?.millisecondsSinceEpoch,
          'lastSuccess': SyncHistoryManager()
              .getPlatformLastSync(id)
              ?.millisecondsSinceEpoch,
          'outcome': manager.outcomeFor(id),
        },
    ],
    'syncing': ref.read(syncStateProvider),
    'hasIssue': manager.lastIssue?.isNotEmpty == true,
    'packages': campusCards(ref, scoped: true),
    'points': rawNames,
    'aliases': ref.read(pickupPointAliasesProvider),
    'removed': store.getBlacklist().length,
    'keep': _health(ref.read(keepAliveControllerProvider)),
  };
}

Future<String> mergePickupPoint(
    ProviderContainer ref, String from, String to) async {
  final a = from.trim();
  final b = to.trim();
  if (a.isEmpty || b.isEmpty || a.length > 96 || b.length > 96) {
    return '请填写两个取件点名';
  }
  if (normalizeStationName(a) == normalizeStationName(b)) {
    return '两个名字相同，无需合并';
  }
  final aliases = ref.read(pickupPointAliasesProvider);
  final canonical = resolveCanonicalName(b, aliases);
  if (normalizeStationName(canonical) == normalizeStationName(a)) {
    return '这两个取件点已合并';
  }
  final commands = ref.read(pickupPointAliasesProvider.notifier);
  // A differently spaced / full-width spelling must not create duplicate rows.
  if (aliases.keys.any((key) =>
      key != a && normalizeStationName(key) == normalizeStationName(a))) {
    await commands.removeAlias(a);
  }
  // Flatten references to a previous canonical name; don't introduce alias loops.
  for (final row in aliases.entries.toList()) {
    if (normalizeStationName(row.value) == normalizeStationName(a)) {
      await commands.setAlias(row.key, canonical);
    }
  }
  await commands.setAlias(a, canonical);
  return '已合并取件点';
}
