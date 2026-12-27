/// 平台账号凭据与Cookie安全存储
///
/// 凭据在落盘前用 Android Keystore 中的 AES-GCM 主密钥加密（`enc:v1:` 前缀标识），
/// 主密钥不可导出且不随备份迁移；加密不可用时拒绝保存登录信息。
library;

import 'dart:async';
import '../../core/models/platform_ids.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:hive/hive.dart';
import 'package:secure_store/secure_store.dart';

import '../keep_alive/keep_alive_worker_bridge.dart';
import 'keep_alive_store.dart';

/// 平台凭据存储 Box 名称（在 main.dart 启动时预先打开）
const String kPlatformAuthBox = 'platform_auth_box';

/// 加密值前缀：用于区分历史明文数据并触发自动迁移
const String _encryptedPrefix = 'enc:v1:';

final platformAuthStoreProvider = Provider<PlatformAuthStore>((ref) {
  return PlatformAuthStore();
});

class PlatformAuthStore {
  static const String _boxName = kPlatformAuthBox;
  static final _changes = StreamController<String>.broadcast(sync: true);
  static Stream<String> get changes => _changes.stream;

  // A refresh response that started before a login change must be ignored.
  static final Object _syncGrant = Object();
  static Future<T> inGrant<T>(String platform, DateTime? grant,
      Future<T> Function() work) => runZoned(work,
          zoneValues: {_syncGrant: (platform, grant)});

  bool _stillCurrent(String platform) {
    final context = Zone.current[_syncGrant];
    if (context is! (String, DateTime?)) return true;
    return context.$1 == platform && context.$2 != null &&
        context.$2 == getBoundTime(platform);
  }


  Box? _box;

  /// 解密后的凭据内存缓存（platform -> cookies），避免同步读取路径需要 await
  static final Map<String, String> _plainCache = {};
  static bool _preloaded = false;
  static Future<void>? _preloadFuture;

  static final RegExp _mtopTkHasReg = RegExp(r'(^|;\s*)_m_h5_tk=');
  static final RegExp _mtopTkReplaceReg = RegExp(r'(^|;\s*)_m_h5_tk=[^;]*');
  static final RegExp _mtopTkEncHasReg = RegExp(r'(^|;\s*)_m_h5_tk_enc=');
  static final RegExp _mtopTkEncReplaceReg =
      RegExp(r'(^|;\s*)_m_h5_tk_enc=[^;]*');

  static String _cookieKey(String platform) => '${platform.toLowerCase()}_cookies';

  static Future<String> _encrypt(String plain) async {
    try {
      final encoded = await secureStoreChannel
          .invokeMethod<String>('encrypt', {'value': plain});
      if (encoded != null && encoded.isNotEmpty) {
        return '$_encryptedPrefix$encoded';
      }
    } catch (_) {
      // Never downgrade to a plaintext session, even on a test build.
    }
    throw StateError('设备暂时无法安全保存登录信息，请检查系统安全设置后重试');
  }

  /// 返回明文；历史明文原样返回，密文解密失败返回 null
  static Future<String?> _decrypt(String stored) async {
    if (!stored.startsWith(_encryptedPrefix)) return stored;
    try {
      final plain = await secureStoreChannel.invokeMethod<String>(
        'decrypt',
        {'value': stored.substring(_encryptedPrefix.length)},
      );
      return plain;
    } catch (e) {
      debugPrint('[AuthStore] decrypt failed: $e');
      return null;
    }
  }

  /// 预加载并解密全部平台凭据；顺带把历史明文重新加密落盘（单飞并发收敛）
  static Future<void> _preload() {
    if (_preloaded) return Future<void>.value();
    final existing = _preloadFuture;
    if (existing != null) return existing;
    final task = _doPreload().whenComplete(() {
      if (identical(_preloadFuture, existing)) {
        _preloadFuture = null;
      }
    });
    _preloadFuture = task;
    return task.whenComplete(() => _preloadFuture = null);
  }

  static Future<void> _doPreload() async {
    if (_preloaded) return;
    try {
      final box = Hive.isBoxOpen(_boxName) ? Hive.box(_boxName) : null;
      if (box == null) return;
      var migrated = false;
      for (final key in box.keys) {
        final k = key.toString();
        if (!k.endsWith('_cookies')) continue;
        final raw = box.get(key) as String?;
        if (raw == null || raw.isEmpty) continue;
        final platform = k.substring(0, k.length - '_cookies'.length);
        final plain = await _decrypt(raw);
        if (plain == null) continue;
        _plainCache[platform] = plain;
        if (_readOnly) continue;
        if (!raw.startsWith(_encryptedPrefix)) {
          // 迁移历史明文
          final encrypted = await _encrypt(plain);
          if (encrypted != plain) {
            await box.put(k, encrypted);
            migrated = true;
          }
        }
      }
      if (_readOnly) {
        _preloaded = true;
        return;
      }
      // Hive 是追加式日志：压缩一次才能真正抹掉磁盘上残留的明文帧
      if (migrated) await box.compact();
      // 加密改造前写入的明文帧无法通过 API 识别，做一次性压缩确保其被清除
      const compactedKey = '_encrypted_compacted_v1';
      if (box.get(compactedKey) != true) {
        await box.compact();
        await box.put(compactedKey, true);
      }
      _preloaded = true;
    } catch (e) {
      debugPrint('[AuthStore] preload error: $e');
    }
  }

  /// 获取已打开的 Box（未打开时尝试直接取用，仍失败则返回 null）
  Box? get _safeBox {
    if (_box != null && _box!.isOpen) return _box;
    if (Hive.isBoxOpen(_boxName)) {
      _box = Hive.box(_boxName);
      return _box;
    }
    return null;
  }

  Future<void> _ensureInit() async {
    if (_box != null && _box!.isOpen) {
      await _preload();
      return;
    }
    try {
      _box = Hive.isBoxOpen(_boxName)
          ? Hive.box(_boxName)
          : await Hive.openBox(_boxName, crashRecovery: !_readOnly);
      await _preload();
    } catch (e) {
      debugPrint('[AuthStore] ensureInit failed: $e');
    }
  }

  /// 启动时预打开存储并解密凭据（在 main.dart 中调用，确保重启后凭据可读）
  /// [readOnly] 供后台 isolate 使用：禁止崩溃恢复截断与明文迁移写入。
  ///
  /// Hive 盒不是多 isolate 安全的；worker 只读凭据时若触发 recovery/compact，
  /// 会与主 isolate 的 token 轮换争抢写偏移，损坏凭据盒。
  static bool _readOnly = false;

  static Future<void> initialize({bool readOnly = false}) async {
    _readOnly = readOnly;
    if (!Hive.isBoxOpen(_boxName)) {
      _preloaded = false;
      _preloadFuture = null;
      _plainCache.clear();
      _blacklistLoaded = false;
      _blacklistCache.clear();
      await Hive.openBox(_boxName, crashRecovery: !readOnly);
    }
    await _preload();
  }

  Future<void> saveCookies(String platform, String cookies) async {
    await _ensureInit();
    final box = _safeBox;
    if (box == null) return;
    final p = platform.toLowerCase();
    final encrypted = await _encrypt(cookies);
    final old = box.get('${p}_grant_sequence') as int? ??
        box.get('${p}_updated_at') as int? ?? 0;
    final now = DateTime.now().millisecondsSinceEpoch;
    final grant = now > old ? now : old + 1;
    // Commit the credential and scope together. Keep the sequence across
    // unbinds to prevent collisions if the device clock is moved backwards.
    await box.putAll({
      _cookieKey(p): encrypted,
      '${p}_updated_at': grant,
      '${p}_grant_sequence': grant,
      '${p}_entry_url': null,
    });
    if (getBoundTime(p)?.millisecondsSinceEpoch != grant) return;
    _plainCache[p] = cookies;
    _blacklistLoaded = false;
    _changes.add(p);
    // 重新绑定时清除旧的失效标记与保活失败/去重/闸门状态
    await setExpired(p, false);
    final keepAlive = KeepAliveStore();
    await keepAlive.setNext(p, null);
    await keepAlive.setFailureCount(p, 0);
    await keepAlive.setLastNotifiedAt(p, null);
    await clearWorkerNotifiedAt(p);
    await clearWorkerGate(p);
  }

  /// 同步成功后就地刷新完整 Cookie 串，不改写「授权绑定时间」与失效标记。
  ///
  /// 供京东/拼多多同步结束回写轮换 Cookie 使用；避免用 [saveCookies]
  /// 误重置 `updated_at`（导致 Cookie 年龄归零）或把已失效标记冲回 false。
  Future<void> refreshCookiesInPlace(String platform, String cookies) async {
    await _ensureInit();
    final box = _safeBox;
    if (box == null) return;
    final p = platform.toLowerCase();
    final grant = getBoundTime(p);
    if (grant == null || !isBound(p) || !_stillCurrent(p)) return;
    final encrypted = await _encrypt(cookies);
    if (grant != getBoundTime(p) || !_stillCurrent(p)) return;
    await box.put(_cookieKey(p), encrypted);
    if (grant == getBoundTime(p)) _plainCache[p] = cookies;
  }

  /// 令牌写回串行化：并发详情请求会同时收到 Set-Cookie 轮换，
  /// 读-改-写不串行会互相覆盖，最后落盘的可能已是服务端作废的旧令牌。
  static Future<void> _tokenWriteChain = Future<void>.value();

  /// 仅就地更新 mtop 令牌字段，不刷新「授权绑定时间」
  ///
  /// 令牌轮换是后台自动行为，不能改写代表用户登录时刻的 updated_at，
  /// 否则设置页显示的授权日期会被反复重置。
  Future<void> updateCookieTokenFields(
    String platform, {
    String? token,
    String? tokenEnc,
  }) {
    final task = _tokenWriteChain.then(
      (_) => _updateCookieTokenFields(platform, token: token, tokenEnc: tokenEnc),
    );
    _tokenWriteChain = task.catchError((_) {});
    return task;
  }

  Future<void> _updateCookieTokenFields(
    String platform, {
    String? token,
    String? tokenEnc,
  }) async {
    await _ensureInit();
    final box = _safeBox;
    if (box == null) return;
    final p = platform.toLowerCase();
    final stored = getCookies(p);
    if (stored == null || stored.isEmpty) return;
    var merged = stored;
    if (token != null) {
      // 边界 (^|;\s*)：否则 `_m_h5_tk=` 会命中 `_m_h5_tk_enc=` 的前缀并污染 enc 值。
      merged = merged.contains(_mtopTkHasReg)
          ? merged.replaceAllMapped(
              _mtopTkReplaceReg,
              (m) => '${m[1]}_m_h5_tk=$token')
          : '$merged; _m_h5_tk=$token';
    }
    if (tokenEnc != null) {
      merged = merged.contains(_mtopTkEncHasReg)
          ? merged.replaceAllMapped(
              _mtopTkEncReplaceReg,
              (m) => '${m[1]}_m_h5_tk_enc=$tokenEnc')
          : '$merged; _m_h5_tk_enc=$tokenEnc';
    }
    await refreshCookiesInPlace(p, merged);
  }

  /// 标记/清除登录失效状态（以时间戳形式存储，避免布尔标记被其它写入路径覆盖）
  Future<void> setExpired(String platform, bool expired) async {
    await _ensureInit();
    final box = _safeBox;
    if (box == null) return;
    if (!_stillCurrent(platform.toLowerCase())) return;
    final key = '${platform.toLowerCase()}_expired_at';
    if (expired) {
      await box.put(key, DateTime.now().millisecondsSinceEpoch);
    } else {
      await box.delete(key);
    }
  }

  bool isExpired(String platform) {
    final box = _safeBox;
    if (box == null || !box.isOpen) return false;
    return box.get('${platform.toLowerCase()}_expired_at') != null;
  }

  /// 读取凭据明文（优先命中已解密的内存缓存）
  String? getCookies(String platform) {
    final p = platform.toLowerCase();
    final cached = _plainCache[p];
    if (cached != null && cached.isNotEmpty) return cached;
    final box = _safeBox;
    if (box == null || !box.isOpen) return null;
    final raw = box.get(_cookieKey(p)) as String?;
    // 未预加载（或解密失败）时不返回密文，避免把密文当凭据使用
    if (raw == null || raw.startsWith(_encryptedPrefix)) return null;
    return raw;
  }

  bool isBound(String platform) {
    final cookies = getCookies(platform);
    return cookies != null && cookies.trim().isNotEmpty;
  }

  Future<void> unbind(String platform) async {
    await _ensureInit();
    final box = _safeBox;
    final p = platform.toLowerCase();
    _plainCache.remove(p);
    if (box != null) {
      await box.deleteAll([_cookieKey(p), '${p}_updated_at',
        '${p}_entry_url', '${p}_expired_at']);
    }
    _plainCache.remove(p);
    _blacklistLoaded = false;
    _changes.add(p);
    // 同时清掉保活调度状态与 worker 标记，避免重新绑定时继承旧的闸门与失败计数
    final keepAlive = KeepAliveStore();
    await keepAlive.setNext(p, null);
    await keepAlive.setFailureCount(p, 0);
    await keepAlive.setLastNotifiedAt(p, null);
    await clearWorkerNotifiedAt(p);
    await clearWorkerGate(p);
    // 压缩日志，抹掉磁盘上残留的凭据帧
    await box?.compact();
  }

  /// 记录用户登录后实际停留的页面地址，供连接器复用（避免猜测各平台的订单页 URL）
  Future<void> saveEntryUrl(String platform, String url) async {
    if (url.trim().isEmpty) return;
    await _ensureInit();
    await _safeBox?.put('${platform.toLowerCase()}_entry_url', url.trim());
  }

  String? getEntryUrl(String platform) {
    final box = _safeBox;
    if (box == null || !box.isOpen) return null;
    return box.get('${platform.toLowerCase()}_entry_url') as String?;
  }

  DateTime? getBoundTime(String platform) {
    final box = _safeBox;
    if (box == null || !box.isOpen) return null;
    final ms = box.get('${platform.toLowerCase()}_updated_at') as int?;
    return ms != null ? DateTime.fromMillisecondsSinceEpoch(ms) : null;
  }

  // ── 已删除/已忽略包裹黑名单（防重新同步时死灰复燃） ──
  static const String _kBlacklistKey = 'deleted_package_blacklist_v2';
  String? _blockPrefix(String id) {
    final source = id.startsWith('JD_') ? 'jd' : id.startsWith('PDD_') ? 'pdd'
        : id.startsWith('TB_') || id.startsWith('CN_') ? 'taobao' : null;
    if (source == null || !isBound(source)) return null;
    final epoch = getBoundTime(source)?.millisecondsSinceEpoch;
    return epoch == null ? null : '$source:$epoch:';
  }
  static final Set<String> _blacklistCache = <String>{};
  static bool _blacklistLoaded = false;

  void _ensureBlacklistLoaded() {
    if (_blacklistLoaded) return;
    _blacklistCache.clear();
    try {
      final box = _safeBox;
      if (box != null && box.isOpen) {
        final list = box.get(_kBlacklistKey);
        if (list is List) {
          final prefixes = [for (final p in kPlatformIds)
            if (isBound(p)) '$p:${getBoundTime(p)?.millisecondsSinceEpoch}:'];
          _blacklistCache.addAll(list.whereType<String>().where((s) =>
              prefixes.any((prefix) => s.startsWith(prefix))));
        }
        _blacklistLoaded = true;
      }
    } catch (e) {
      debugPrint('[AuthStore] load blacklist error: $e');
    }
  }

  /// 将已删除包裹的 ID 与有效单号加入黑名单
  void addToBlacklist(String id, {String? trackingNumber}) {
    _ensureBlacklistLoaded();
    final ns = _blockPrefix(id.trim());
    if (ns == null) return;
    final cleanId = id.trim();
    if (cleanId.isNotEmpty) _blacklistCache.add(ns + cleanId);
    final cleanTracking = trackingNumber?.trim();
    if (cleanTracking != null && cleanTracking.isNotEmpty && !cleanTracking.contains('-')) {
      _blacklistCache.add(ns + cleanTracking);
    }
    _saveBlacklist();
  }

  /// 移除黑名单记录（用户主动重新添加或恢复时使用）
  void removeFromBlacklist(String id, {String? trackingNumber}) {
    _ensureBlacklistLoaded();
    final ns = _blockPrefix(id.trim());
    if (ns == null) return;
    _blacklistCache.remove(ns + id.trim());
    if (trackingNumber != null) {
      _blacklistCache.remove(ns + trackingNumber.trim());
    }
    _saveBlacklist();
  }

  /// 检查包裹 ID 或运单号是否在黑名单中
  bool isBlacklisted(String id, {String? trackingNumber}) {
    _ensureBlacklistLoaded();
    final ns = _blockPrefix(id.trim());
    if (ns == null) return false;
    final cleanId = id.trim();
    if (cleanId.isNotEmpty && _blacklistCache.contains(ns + cleanId)) return true;
    final cleanTracking = trackingNumber?.trim();
    if (cleanTracking != null && cleanTracking.isNotEmpty && _blacklistCache.contains(ns + cleanTracking)) {
      return true;
    }
    return false;
  }

  /// 获取当前所有已黑名单的标识集合
  Set<String> getBlacklist() {
    _ensureBlacklistLoaded();
    return Set.unmodifiable(_blacklistCache);
  }

  /// 清空黑名单缓存与持久化数据（测试或用户重置时使用）
  void clearBlacklist() {
    _blacklistCache.clear();
    _blacklistLoaded = true;
    _saveBlacklist();
  }

  void _saveBlacklist() {
    try {
      final box = _safeBox;
      if (box != null && box.isOpen) {
        box.put(_kBlacklistKey, _blacklistCache.toList());
      }
    } catch (e) {
      debugPrint('[AuthStore] save blacklist error: $e');
    }
  }
}
