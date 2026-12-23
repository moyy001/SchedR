import 'package:flutter/material.dart';

/// Hide the platform's URL-bearing Chromium error page. A failed request is
/// never a completed login. The account card remains usable after navigating back.
class CampusWebRetry extends StatelessWidget {
  const CampusWebRetry({
    super.key,
    required this.retry,
    required this.close,
    this.timeout = false,
  });

  final VoidCallback retry;
  final VoidCallback close;
  final bool timeout;

  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    return ColoredBox(
      color: Theme.of(context).scaffoldBackgroundColor,
      child: Center(
        child: SingleChildScrollView(
          padding: const EdgeInsets.all(24),
          child: Card(
            margin: EdgeInsets.zero,
            elevation: 0,
            color: colors.surface,
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(22),
              side: BorderSide(color: colors.outlineVariant, width: 0.5),
            ),
            child: Padding(
              padding: const EdgeInsets.all(20),
              child: Column(mainAxisSize: MainAxisSize.min, children: [
                Icon(Icons.wifi_off_rounded, color: colors.primary, size: 32),
                const SizedBox(height: 12),
                Text(
                  timeout ? '网页加载超时' : '暂时无法打开平台网页',
                  textAlign: TextAlign.center,
                  style: const TextStyle(
                      fontSize: 17, fontWeight: FontWeight.w600),
                ),
                const SizedBox(height: 8),
                Text(
                  '请检查网络后重试。返回不会解除已有绑定。',
                  textAlign: TextAlign.center,
                  style:
                      TextStyle(color: colors.onSurfaceVariant, fontSize: 14),
                ),
                const SizedBox(height: 18),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton(
                    onPressed: retry,
                    style: FilledButton.styleFrom(
                      minimumSize: const Size(0, 44),
                      shape: RoundedRectangleBorder(
                          borderRadius: BorderRadius.circular(12)),
                    ),
                    child: const Text('重新加载'),
                  ),
                ),
                TextButton(onPressed: close, child: const Text('返回快递账号')),
              ]),
            ),
          ),
        ),
      ),
    );
  }
}
