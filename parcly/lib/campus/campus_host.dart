// SchedR Campus: keep native navigation/cards, drive the real Parcly services.
import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:workmanager/workmanager.dart';

import '../core/engine/login_session_gate.dart';
import '../core/models/platform_ids.dart';
import '../platform/connectors/connector_manager.dart';
import '../platform/keep_alive/keep_alive_controller.dart';
import '../platform/notification/notification_adapter.dart';
import '../platform/storage/platform_auth_store.dart';
import '../platform/sync/background_sync_service.dart';
import '../ui/providers/package_provider.dart';
import '../ui/providers/pickup_point_alias_provider.dart';
import '../ui/providers/platform_auth_status_provider.dart';
import '../ui/screens/login/platform_login_flow.dart';
import '../ui/screens/pdd/pdd_web_screen.dart';
import 'campus_data.dart';

const _host = MethodChannel('com.schedule.rachelding.campus/parcly');

/// The scope is shared by the native cards, account controls and temporary web pages.
/// Never return credentials, access URLs or response bodies to the UI.
class CampusHost {
  CampusHost(this.ref);
  final ProviderContainer ref;
  final GlobalKey<_WebRootState> _web = GlobalKey<_WebRootState>();
  Timer? _updates;
  bool _busy = false;
  bool _webBusy = false;

  void start() {
    _host.setMethodCallHandler(_handle);
    ref.listen(packageListProvider, (_, __) => _publishSoon());
    ref.listen(syncStateProvider, (_, __) => _publishSoon());
    ref.listen(pickupPointAliasesProvider, (_, __) => _publishSoon());
    ref.listen(keepAliveControllerProvider, (_, __) => _publishSoon());
    unawaited(ref.read(keepAliveControllerProvider.notifier).start());
    runApp(UncontrolledProviderScope(
      container: ref,
      child: MaterialApp(
        title: '快递账号',
        debugShowCheckedModeBanner: false,
        themeMode: ThemeMode.system,
        theme: _theme(Brightness.light),
        darkTheme: _theme(Brightness.dark),
        home: _WebRoot(key: _web),
      ),
    ));
    _publishSoon();
  }

  ThemeData _theme(Brightness mode) {
    final scheme = ColorScheme.fromSeed(
      seedColor: const Color(0xff174b8e),
      brightness: mode,
    );
    return ThemeData(
      useMaterial3: true,
      colorScheme: scheme,
      scaffoldBackgroundColor: mode == Brightness.light
          ? const Color(0xffededf1)
          : const Color(0xff0b0b0b),
      appBarTheme: AppBarTheme(
        backgroundColor: scheme.surface,
        foregroundColor: scheme.onSurface,
        scrolledUnderElevation: 0,
      ),
    );
  }

  void _publishSoon() {
    _updates ??= Timer(const Duration(milliseconds: 60), () async {
      _updates = null;
      try {
        await _host.invokeMethod<void>('snapshot', campusSnapshot(ref));
      } catch (_) {
        await _host.invokeMethod<void>('error', '快递数据暂时不可用，请重试');
      }
    });
  }

  Future<void> _openPage(String target) async {
    if (_webBusy) return;
    _webBusy = true;
    var ok = false;
    try {
      // A cached engine can receive the activity callback before the initial frame.
      for (var i = 0; i < 100 && _web.currentState == null; i++) {
        await Future<void>.delayed(const Duration(milliseconds: 40));
      }
      final root = _web.currentState;
      if (root == null || !root.mounted) return;
      ok = await root.open(target);
    } catch (_) {
      await _host.invokeMethod<void>('error', '网页登录未完成，请检查系统 WebView 或网络');
    } finally {
      _webBusy = false;
      ref.invalidate(platformAuthStatusProvider);
      _publishSoon();
      await _host.invokeMethod<void>('closeWeb', ok);
    }
  }

  Future<void> _cancelReminders() async {
    final notifications = NotificationAdapter();
    for (final p in ref.read(packageListProvider)) {
      await notifications.cancelNotification(p.id);
    }
  }

  Future<Object?> _handle(MethodCall call) async {
    final args = Map<String, dynamic>.from((call.arguments as Map?) ?? {});
    String field(String key) => (args[key] as String?)?.trim() ?? '';
    final id = field('id');
    final known = kPlatformIds.contains(id);
    final manager = ref.read(connectorManagerProvider);
    final store = ref.read(platformAuthStoreProvider);
    final keep = ref.read(keepAliveControllerProvider.notifier);
    final packages = ref.read(packageListProvider.notifier);

    if (call.method == 'identity') {
      final binding = args['boundAt'];
      if (!known || binding is! int) return const {'state': 'changed'};
      int? currentBinding() {
        if (_webBusy || !store.isBound(id) || store.isExpired(id)) return null;
        return store.getBoundTime(id)?.millisecondsSinceEpoch;
      }

      const service = MethodChannel(
        'com.schedule.rachelding.campus/identity-service',
      );
      final response = await requestBoundIdentity(
        platform: id,
        expectedBinding: binding,
        currentBinding: currentBinding,
        currentSession: () => store.getCookies(id),
        issue: (fields) => service.invokeMapMethod<Object?, Object?>(
          'issue',
          {'platform': id, 'session': fields},
        ),
      );
      if (response['state'] == 'changed') _publishSoon();
      return response;
    }

    if (call.method == 'page') {
      if (!known && id != 'shop') return '暂不支持该平台';
      unawaited(_openPage(id));
      return null;
    }
    // A lookup after a forced sync must not race the debounced UI event.
    if (call.method == 'current') return campusSnapshot(ref);
    if (call.method == 'read') {
      _publishSoon();
      return null;
    }
    if (call.method == 'tracks') {
      final p = ref
          .read(packageListProvider)
          .where((item) => item.id == id)
          .firstOrNull;
      return p == null ? <Fields>[] : campusTracks(p);
    }
    // Test the very same plugin and channel as a real arrival. No account,
    // connector, sample order, or notification flags on packages are involved.
    if (call.method == 'testArrival') {
      final adapter = NotificationAdapter();
      await adapter.initialize();
      if (!await adapter.pickupNotificationsEnabled()) {
        return '请先开启取件码提醒并允许快递通知';
      }
      await adapter.notify(
        id: 8403,
        title: '快递通知测试',
        body: '这是一条测试消息，不代表有新包裹。',
      );
      return '已发送快递测试通知，请下拉通知栏查看';
    }
    if (call.method == 'cancelArrivals') {
      await _cancelReminders();
      return null;
    }
    if (call.method == 'poll' &&
        (_webBusy || _busy || ref.read(syncStateProvider))) {
      return true; // Do not compete with a foreground login or a running sync.
    }
    if (_busy) return '正在处理，请稍候';
    _busy = true;
    try {
      switch (call.method) {
        case 'poll':
          if (!kPlatformIds.any(store.isBound)) return true;
          if (!await NotificationAdapter().pickupNotificationsEnabled()) {
            return true;
          }
          await manager.syncAll();
          await packages.waitForArrivalPosts();
          return true;
        case 'sync':
        case 'force':
        case 'restoreDeleted':
          if (ref.read(syncStateProvider)) return '正在同步，请稍候';
          if (call.method == 'restoreDeleted' && store.getBlacklist().isEmpty) {
            return '没有已删除的包裹';
          }
          if (!kPlatformIds.any(store.isBound)) return '请先登录快递账号';
          if (call.method == 'restoreDeleted') {
            store.clearBlacklist();
          }
          final n = known
              ? await manager.syncWithConnectors(
                  manager.realConnectors
                      .where((c) => c.platformId == id)
                      .toList(),
                )
              : await manager.syncAll(force: call.method == 'force');
          if (manager.lastIssue?.isNotEmpty == true) {
            return '部分平台同步失败，已保留原有包裹';
          }
          return '已同步，处理 $n 条记录';
        case 'unbind':
          if (!known) return '请选择平台';
          if (ref.read(syncStateProvider)) return '请等同步完成后再解绑';
          await store.unbind(id);
          manager.clearLastIssueFor(id);
          ref.invalidate(platformAuthStatusProvider);
          await keep.refresh();
          return '已解除绑定';
        case 'picked':
        case 'undo':
        case 'delete':
          if (!ref.read(packageListProvider).any((p) => p.id == id)) {
            return '包裹状态已更新';
          }
          if (call.method == 'picked') packages.markPickedUp(id);
          if (call.method == 'undo') packages.restorePackage(id);
          if (call.method == 'delete') packages.removePackage(id);
          return null;
        case 'clear':
          if (ref.read(syncStateProvider)) return '请等同步完成后再清空';
          await _cancelReminders();
          await packages.clearAll();
          return '已清空同步包裹，绑定关系保留';
        case 'clearCompleted':
          if (ref.read(syncStateProvider)) return '请等同步完成后再清空';
          await packages.clearCompleted();
          return '已清空已完成包裹';
        case 'alias':
          return await mergePickupPoint(ref, field('from'), field('to'));
        case 'unmerge':
          await ref
              .read(pickupPointAliasesProvider.notifier)
              .removeAlias(field('from'));
          return '已取消合并';
        case 'keep':
          if (id.isEmpty) {
            await keep.setEnabled(args['enabled'] == true);
          } else if (known) {
            await keep.setPlatformEnabled(id, args['enabled'] == true);
          }
          return null;
        case 'health':
          await keep.refresh();
          return null;
        case 'heartbeat':
          if (!kPlatformIds.any(store.isBound)) return '请先登录快递账号';
          await keep.manualKeepAlive();
          return '已检查，结果见保活记录';
        case 'testWorker':
          await Workmanager().registerOneOffTask(
            'parcly_campus_worker_test',
            'keepAliveTask',
            initialDelay: const Duration(seconds: 3),
            constraints: Constraints(networkType: NetworkType.connected),
          );
          return '已提交后台测试，联网后由系统安排';
        default:
          throw MissingPluginException();
      }
    } catch (_) {
      return '操作未完成，请稍后重试';
    } finally {
      _busy = false;
      _publishSoon();
    }
  }
}

// Only the platform web flow is rendered by Flutter. Native Compose owns every
// package card, bottom tab, settings page and the pickup identity code.
class _WebRoot extends ConsumerStatefulWidget {
  const _WebRoot({super.key});
  @override
  ConsumerState<_WebRoot> createState() => _WebRootState();
}

class _WebRootState extends ConsumerState<_WebRoot> {
  late final BackgroundSyncService service;
  @override
  void initState() {
    super.initState();
    service = BackgroundSyncService(ref)..initialize();
  }

  @override
  void dispose() {
    service.dispose();
    super.dispose();
  }

  Future<bool> open(String id) async {
    if (id == 'shop') {
      await PddWebScreen.open(context);
      return false;
    }
    final info = kPlatforms.firstWhere((item) => item.id == id);
    return openPlatformLogin(
      context,
      ref,
      platform: info.id,
      displayName: info.displayName,
      brandColor: info.brandColor,
    );
  }

  @override
  Widget build(BuildContext context) => const Scaffold(
        body: Center(child: CircularProgressIndicator.adaptive()),
      );
}
