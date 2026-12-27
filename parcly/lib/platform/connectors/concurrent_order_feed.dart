// Two independent sources: a slow station must not hide faster order rows,
// and a failed order list must not discard pickup codes from the station.
import 'dart:async';

Stream<T> concurrentOrderFeed<T>(Stream<T> orders, Stream<T> pickups) {
  final subscriptions = <StreamSubscription<T>>[];
  late final StreamController<T> output;
  var remaining = 2;
  void listen(Stream<T> stream) {
    subscriptions.add(stream.listen(
      output.add,
      onError: output.addError,
      onDone: () {
        if (--remaining == 0) output.close();
      },
    ));
  }

  output = StreamController<T>(
    onListen: () {
      listen(orders);
      listen(pickups);
    },
    onPause: () {
      for (final s in subscriptions) {
        s.pause();
      }
    },
    onResume: () {
      for (final s in subscriptions) {
        s.resume();
      }
    },
    onCancel: () async {
      await Future.wait(subscriptions.map((s) => s.cancel()));
    },
  );
  return output.stream;
}
