/// 平台连接管理器 - 仅调度真实已绑定平台同步并汇总数据流
library;

import 'dart:async';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import '../../core/models/package_status.dart';
import '../../ui/providers/package_provider.dart';
import 'platform_connector.dart';
import 'taobao_connector.dart';
import '../storage/parcel_scope.dart';
import 'jd_connector.dart';
import 'pdd_connector.dart';
import '../storage/platform_auth_store.dart';
import '../sync/sync_history_manager.dart';

final connectorManagerProvider = Provider<ConnectorManager>((ref) {
  final manager = ConnectorManager(ref);
  return manager;
});

final syncStateProvider = StateProvider<bool>((ref) => false);

/// P42-b：每平台同步腿硬超时（> 京东 streamSync 15s）。
///
/// 真机日志：三平台并行冷启动 WebView 时，京东 13.7s、拼多多 17s 才返回首包，
/// 12s 会把已经拿到的数据误杀成「同步失败」。
const Duration kConnectorPerPlatformTimeout = Duration(seconds: 26);
const Duration kInteractiveSyncTimeout = Duration(seconds: 38);
// Cleanup must not keep the aggregate sync in the loading state when a
// connector is stuck in a WebView future after its leg times out.
const Duration kConnectorCancelTimeout = Duration(seconds: 2);
const Duration kAuthCheckTimeout = Duration(seconds: 3);

final RegExp _shelfCodeReg = RegExp(r'^\d{1,3}-\d{1,3}-\d{2,5}$');

class ConnectorManager {
  final Ref _ref;
  final List<PlatformConnector> _realConnectors = [];
  String? _lastIssue;
  // Fixed, non-sensitive outcomes only; never send exception messages or
  // provider HTML to the native screen.
  final _outcomes = <String, (DateTime?,String)>{};
  String? outcomeFor(String p) {
    final result = _outcomes[p];
    if (result == null || result.$1 != PlatformAuthStore().getBoundTime(p)) return null;
    return result.$2;
  }


  /// 本次同步是否为用户主动触发的强制重拉（忽略「24 小时内已同步」跳过）
  bool _forceRefetch = false;

  /// 本次同步是否强制重拉已签收且有轨迹的订单详情
  bool _forceSignedDetail = false;

  ConnectorManager(this._ref) {
    _realConnectors.addAll([
      TaobaoH5Connector(
        reconcile: (rows) => _ref.read(packageListProvider.notifier).reconcileTaobao(rows),
        getActiveTrackingNumbers: () {
          final list = _ref.read(packageListProvider);
          return list
              .where((p) =>
                  ParcelScope.owner(p.platform) == 'taobao' &&
                  p.status == PackageStatus.arrived &&
                  !_shelfCodeReg.hasMatch(p.pickupCode.trim()))
              .map((p) => p.trackingNumber.trim())
              .where((tn) => tn.isNotEmpty && !tn.contains('-'))
              .toList();
        },
        // 已签收订单只请求一次详情：连接器请求前查本地包裹
        getLocalPackages: () => _ref.read(packageListProvider)
            .where((p) => ParcelScope.owner(p.platform) == 'taobao').toList(),
        shouldForceRefetch: () => _forceRefetch,
        shouldForceSignedDetail: () => _forceSignedDetail,
      ),
      JdH5Connector(getLocalPackages: () => _ref.read(packageListProvider).where((p) => p.platform == 'jd').toList()),
      PddH5Connector(
        getLocalPackages: () => _ref.read(packageListProvider).where((p) => p.platform == 'pdd').toList(),
        shouldForceRefetch: () => _forceRefetch,
      ),
    ]);
  }

  List<PlatformConnector> get realConnectors => List.unmodifiable(_realConnectors);

  /// 最近一次同步出现的可提示问题（如登录态失效）
  String? get lastIssue => _lastIssue;

  /// 用户重新授权后清理上一次的失效提示，避免设置页残留旧状态
  ///
  /// 注意：会清空**全部**平台的 issue。单平台重登请用 [clearLastIssueFor]。
  void clearLastIssue() {
    _lastIssue = null;
    for (final c in _realConnectors) {
      c.clearLastIssue();
    }
  }

  /// 只清某一个平台的 issue，并重建汇总 [_lastIssue]
  ///
  /// 前端重登某一平台时应优先调用本方法，避免把其它平台仍有效的失效提示抹掉。
  void clearLastIssueFor(String platform) {
    final p = platform.toLowerCase();
    _outcomes.remove(p);
    for (final c in _realConnectors) {
      if (c.platformId.toLowerCase() != p) continue;
      c.clearLastIssue();
    }
    _rebuildLastIssue();
  }

  void _rebuildLastIssue() {
    String? merged;
    for (final c in _realConnectors) {
      final issue = c.lastIssue;
      if (issue == null) continue;
      merged = merged == null ? issue : '$merged;$issue';
    }
    _lastIssue = merged;
  }

  /// 触发所有可用真实平台在途包裹聚合同步
  /// [onEarlyProgress]：首批在途件到达或首个通道完成时触发，供 UI 提前结束下拉刷新动画
  /// [force]：忽略「24 小时内已同步」跳过，强制重新拉取订单详情
  /// [forceSignedDetail]：忽略「已签收且本地有轨迹」跳过，强制重拉已签收订单详情
  Future<int> syncAll({
    void Function()? onEarlyProgress,
    bool force = false,
    bool forceSignedDetail = false,
  }) async {
    final activeRealConnectors = <PlatformConnector>[];
    for (final c in _realConnectors) {
      // The shipped connectors only read local auth state, but keep a hard
      // bound so a damaged/locked store cannot leave the native board in
      // "正在同步包裹…" forever before the real sync starts.
      final auth = await c.isAuthenticated().timeout(
        kAuthCheckTimeout,
        onTimeout: () {
          debugPrint('[ConnectorManager] ${c.platformId} auth check timed out');
          return false;
        },
      );
      if (auth && !PlatformAuthStore().isExpired(c.platformId)) {
        activeRealConnectors.add(c);
      }
    }
    return syncWithConnectors(
      activeRealConnectors,
      onEarlyProgress: onEarlyProgress,
      force: force,
      forceSignedDetail: forceSignedDetail,
    );
  }

  /// 以指定连接器列表执行同步（支持依赖注入与单测）
  Future<int> syncWithConnectors(
    List<PlatformConnector> connectors, {
    void Function()? onEarlyProgress,
    bool force = false,
    bool forceSignedDetail = false,
    /// 单测可缩短；生产默认 [kConnectorPerPlatformTimeout]
    Duration? perPlatformTimeout,
  }) async {
    debugPrint('[ConnectorManager] syncWithConnectors invoked (${connectors.length} connectors)');
    final syncState = _ref.read(syncStateProvider.notifier);
    if (syncState.state) {
      debugPrint('[ConnectorManager] already syncing, skip');
      return 0;
    }

    syncState.state = true;
    _forceRefetch = force;
    _forceSignedDetail = forceSignedDetail;
    final notifier = _ref.read(packageListProvider.notifier);
    // A preview and its enriched detail are two emissions for one order.
    final received = <String>{};
    final sw = Stopwatch()..start();
    _lastIssue = null;

    var earlyProgressFired = false;
    void triggerEarly() {
      if (!earlyProgressFired) {
        earlyProgressFired = true;
        onEarlyProgress?.call();
      }
    }

    try {
      debugPrint('[ConnectorManager] Active connectors: ${connectors.map((e) => e.platformId).toList()}');
      if (connectors.isEmpty) {
        triggerEarly();
        return 0;
      }

      final legTimeout = perPlatformTimeout ??
          (force ? kInteractiveSyncTimeout : kConnectorPerPlatformTimeout);
      final futures = connectors.map((connector) async {
        final cw = Stopwatch()..start();
        var completed = false;
        var timedOut = false;
        var acceptRows = true;
        final auth = PlatformAuthStore();
        final boundAt = auth.getBoundTime(connector.platformId);
        try {
          // P42-b：单腿硬超时；只结束本平台 future，不取消其它平台
          await PlatformAuthStore.inGrant(connector.platformId, boundAt, () async {
            await for (final package in connector.streamSync()) {
              // Future.timeout alone cannot cancel a late stream event. Never
              // repopulate the board from an old task or a replaced login.
              if (!acceptRows || boundAt != auth.getBoundTime(connector.platformId)) break;
              if (!auth.isBlacklisted(package.id, trackingNumber: package.trackingNumber)) {
                notifier.addPackage(package);
                received.add(package.id);
                if (package.status == PackageStatus.delivering ||
                    package.status == PackageStatus.arrived ||
                    package.status == PackageStatus.transit) {
                  triggerEarly();
                }
              }
            }
          }).timeout(legTimeout);
          completed = true;
        } on TimeoutException {
          timedOut = true;
          acceptRows = false;
          debugPrint(
            '[ConnectorManager] ${connector.platformId} sync timed out '
            '(${legTimeout.inMilliseconds}ms)',
          );
          // 超时只结束 Future 不会取消 stream，显式通知连接器停手
          await _cancelBounded(connector);
          // 若连接器内部已给出明确问题（如登录失效），优先保留；否则报超时 soft issue
          final msg = connector.lastIssue ??
              '${connector.displayName}暂时不可达或同步超时，已保留旧数据';
          if (_lastIssue == null || !_lastIssue!.contains(msg)) {
            _lastIssue = _lastIssue == null ? msg : '$_lastIssue；$msg';
          }
        } catch (e, stack) {
          debugPrint('[ConnectorManager] Error syncing ${connector.platformId}: ${e.runtimeType}\n$stack');
          await _cancelBounded(connector);
          final msg = connector.lastIssue ??
              '${connector.displayName}同步响应异常，已保留旧数据';
          if (_lastIssue == null || !_lastIssue!.contains(msg)) {
            _lastIssue = _lastIssue == null ? msg : '$_lastIssue；$msg';
          }
        } finally {
          acceptRows = false;
          cw.stop();
          triggerEarly();
          debugPrint('[ConnectorManager] ${connector.platformId} sync took ${cw.elapsedMilliseconds}ms');
          // 只记录真正完成的同步：超时/软失败/登录失效若也记，会误让保活跳过 6 小时心跳
          final authExpired = PlatformAuthStore().isExpired(connector.platformId);
          final sameGrant = boundAt == auth.getBoundTime(connector.platformId);
          if (sameGrant) {
            final problem = connector.lastIssue ?? '';
            final code = authExpired ? 'expired'
                : timedOut ? 'timeout'
                : problem.contains('轨迹') ? 'tracks'
                : problem.contains('列表') ? 'list'
                : problem.contains('驿站') ? 'station'
                : !completed || !connector.lastSyncSucceeded ? 'incomplete'
                : connector is TaobaoH5Connector && connector.recentLimitReached ? 'recent'
                : 'ok';
            _outcomes[connector.platformId] = (boundAt, code);
          }
          if (sameGrant && completed && connector.lastSyncSucceeded && !authExpired) {
            await SyncHistoryManager().recordPlatformSync(connector.platformId);
          }
          // 京东 DOM 兜底的伪 id 会随标题变化，清掉本轮没再产出的旧卡；
          // 结构化订单列表成功解析时（即使过滤后 0 单）也清理：
          // 结构化源已判定没有快递时，DOM 伪卡不应继续留在列表里。
          if (sameGrant && completed &&
              connector is JdH5Connector &&
              connector.lastSyncCompleted &&
              connector.lastSyncSawStructuredList) {
            notifier.pruneJdSyntheticCardsNotIn(connector.lastSyncYieldedIds);
          }
          final issue = sameGrant ? connector.lastIssue : null;
          if (issue != null && (_lastIssue == null || !_lastIssue!.contains(issue))) {
            _lastIssue = _lastIssue == null ? issue : '$_lastIssue；$issue';
          }
        }
      });

      await Future.wait(futures);
      sw.stop();
      debugPrint('[ConnectorManager] sync done: ${received.length} packages in ${sw.elapsedMilliseconds}ms');
      return received.length;
    } finally {
      _forceRefetch = false;
      _forceSignedDetail = false;
      syncState.state = false;
    }
  }

  /// Cancellation is best-effort cleanup.  A connector must not be allowed to
  /// hold [Future.wait] (and therefore syncStateProvider) open indefinitely.
  Future<void> _cancelBounded(PlatformConnector connector) async {
    try {
      await connector.cancelSync().timeout(kConnectorCancelTimeout);
    } on TimeoutException {
      debugPrint('[ConnectorManager] ${connector.platformId} cancel timed out');
    } catch (e) {
      debugPrint('[ConnectorManager] ${connector.platformId} cancel failed: $e');
    }
  }
}
