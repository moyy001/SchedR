import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/models/platform_ids.dart';
import 'platform_auth_store.dart';

/// A local session generation, never a cookie, phone number or account name.
/// Renewal keeps the same scope. An explicit new login starts clean even when
/// the provider doesn't expose a stable account identifier.
class ParcelScope {
  final Map<String, int> bindings;
  ParcelScope(Map<String, int> epochs) : bindings = Map.unmodifiable(epochs);

  factory ParcelScope.current() {
    final auth = PlatformAuthStore();
    return ParcelScope({
      for (final id in kPlatformIds)
        if (auth.isBound(id) && auth.getBoundTime(id) != null)
          id: auth.getBoundTime(id)!.millisecondsSinceEpoch,
    });
  }

  static String? owner(String? source) => switch (source) {
        'taobao' || 'tmall' || 'cainiao' => 'taobao',
        'pdd' || 'jd' => source,
        _ => null,
      };

  String? prefix(String? platform) {
    final id = owner(platform);
    final epoch = bindings[id];
    if (id == null || epoch == null || epoch <= 0) return null;
    return 'v2:$id:$epoch:';
  }

  String? key(String? platform, String id) {
    final ns = prefix(platform);
    if (ns == null || id.isEmpty || id.length + ns.length > 255) return null;
    return '$ns$id';
  }

  bool owns(String? platform, String id, Object? storedKey) =>
      storedKey is String && key(platform, id) == storedKey;

  bool manages(Object? key) =>
      key is String &&
      kPlatformIds.any((id) {
        final ns = prefix(id);
        return ns != null && key.startsWith(ns);
      });

  // Aliases can refer to stations shared by several platforms. Bind the whole
  // mapping to this exact set of grants, not just the first one.
  String get aliasKey =>
      "entries.v2.${kPlatformIds.map((id) => bindings[id] ?? 0).join('.')}";
}

typedef ScopeReader = ParcelScope Function();
final scopeReaderProvider = Provider<ScopeReader>((ref) => ParcelScope.current);
