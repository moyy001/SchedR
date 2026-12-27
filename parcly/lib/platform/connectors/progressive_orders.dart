import 'dart:async';
import 'recent_order_feed.dart';
import 'concurrent_limiter.dart';

/// A null detail is a failed detail, not an absent order. Preview events
/// are emitted as soon as the page is parsed, before any item fetch.
typedef OrderEvent<T> = ({RecentOrder order, bool preview, T? detail});

Stream<OrderEvent<T>> progressiveOrders<T>({
  required Stream<List<RecentOrder>> pages,
  required bool Function() cancelled,
  required bool Function(RecentOrder) shouldFetch,
  required Future<T?> Function(RecentOrder) fetch,
  required void Function() listIncomplete,
  int historyLimit = 12,
  int concurrency = 3,
}) {
  final limiter = ConcurrentLimiter(maxConcurrent: concurrency);
  late final StreamController<OrderEvent<T>> results;
  var stopped = false;
  bool active() => !stopped && !cancelled() && !results.isClosed;
  Future<void> detail(RecentOrder row) => limiter.run(() async {
        if (!active()) return;
        T? result;
        try {
          result = await fetch(row);
        } catch (_) {
          // Continue the other rows. The consumer will flag this row as partial.
        }
        if (active()) results.add((order: row, preview: false, detail: result));
      });

  Future<void> pump() async {
    final pending = <Future<void>>[];
    final history = <RecentOrder>[];
    try {
      try {
        await for (final rows in pages) {
          if (!active()) return;
          for (final o in rows) {
            results.add((order: o, preview: true, detail: null));
            if (!o.hasLogistics || !shouldFetch(o)) continue;
            if (o.active != null) {
              pending.add(detail(o));
            } else if (history.length < historyLimit) {
              history.add(o);
            }
          }
        }
      } catch (_) {
        if (active()) listIncomplete();
      }
      // Keep secondary history lookups out of the active-order queue.
      if (active()) pending.addAll(history.map(detail));
      await Future.wait(pending);
    } finally {
      if (!results.isClosed) unawaited(results.close());
    }
  }

  results = StreamController<OrderEvent<T>>(
    onListen: () {
      unawaited(pump());
    },
    onCancel: () {
      stopped = true;
    },
  );
  return results.stream;
}
