// Converts a confirmed order-list row into a displayable item even when the
// separate carrier/trajectory call is slow. No account or HTTP code here.
import 'dart:convert';

import '../../core/engine/logistics_status_engine.dart';
import '../../core/models/package.dart';
import '../../core/models/package_status.dart';
import '../../core/parser/taobao_trace_parser.dart';
import '../../core/sanitizer/goods_name_cleaner.dart';
import '../../core/utils/image_url.dart';
import 'taobao_sync_rules.dart';

/// A list response may add a card or advance it, never erase an arrival,
/// a manual pickup, a tracking number or a more specific delivery phase.
bool shouldShowOrder(PackageStatus status, Package? previous) {
  int phase(PackageStatus value) => switch (value) {
        PackageStatus.pendingShipment => 1,
        PackageStatus.transit => 2,
        PackageStatus.delivering => 3,
        _ => 0,
      };
  if (phase(status) == 0) return false;
  if (previous == null) return true;
  return previous.pickedUpAt == null &&
      previous.pickupCode.trim().isEmpty &&
      phase(previous.status) > 0 &&
      phase(previous.status) < phase(status);
}

Package orderSummary({
  required String id,
  required String platform,
  required PackageStatus status,
  required String name,
  required String image,
}) =>
    Package(
      id: id,
      trackingNumber: '',
      courier: CourierType.other,
      platform: platform,
      goodsName: name.isEmpty ? '商品详情待更新' : name,
      goodsImageUrl: image.isEmpty ? null : image,
      urgency: LogisticsStatusEngine.urgencyFor(status: status, pickupCode: ''),
      status: status,
      addedAt: DateTime.now(),
    );

class RecentOrder {
  final String orderId;
  final String goodsName;
  final String goodsPic;
  final bool hasLogistics;
  final PackageStatus? active;

  const RecentOrder(this.orderId, this.goodsName, this.goodsPic,
      this.hasLogistics, this.active);

  Package? preview(Iterable<Package> local) {
    final phase = active;
    if (phase == null ||
        !shouldShowOrder(phase, findLocalTaobaoPackage(local, orderId))) {
      return null;
    }
    return orderSummary(
      id: taobaoPackageId(orderId),
      platform: 'taobao',
      status: phase,
      name: goodsName,
      image: goodsPic,
    );
  }
}

String _text(Object? value) =>
    value is String || value is num ? value.toString().trim() : '';

Map? _map(dynamic value) {
  if (value is Map) return value;
  if (value is String && value.trimLeft().startsWith('{')) {
    try {
      final decoded = jsonDecode(value);
      if (decoded is Map) return decoded;
    } on FormatException {
      return null;
    }
  }
  return null;
}

PackageStatus? _activePhase(String text) {
  // A buyer may still see a "confirm receipt" action after delivery. Never
  // map explicit signed/finished/pickup states back to an active shipment.
  if (RegExp('已签收|本人签收|已取件|已完成|交易成功|已送达|待取件|自提点|驿站|已入库|待评价|已收货')
      .hasMatch(text)) {
    return null;
  }
  if (RegExp('派送中|派件中|配送中|正在派送|正在配送|正在派件|派送途中').hasMatch(text)) {
    return PackageStatus.delivering;
  }
  if (RegExp('待发货|等待.{0,5}发货|尚未发货|未发货|未寄出|待寄出|待出库|备货中').hasMatch(text)) {
    return PackageStatus.pendingShipment;
  }
  if (RegExp('已发货|已寄出|已发出|已交运|待收货|等待买家确认收货|等待收货|已揽收|已揽件|运输中|运输途中|在途|已出库|快递已收件')
      .hasMatch(text)) {
    return PackageStatus.transit;
  }
  if (RegExp('已付款|付款成功|已支付').hasMatch(text)) {
    return PackageStatus.pendingShipment;
  }
  return null;
}

/// Absence from a page is not a cancellation. Only explicit order-level
/// decisions can settle a previously shown *active* order.
enum OrderResolution { withdrawn, delivered }

OrderResolution? orderResolution(String text) {
  if (RegExp(
          '部分|申请|审核|处理中|退款中|退货中|拒绝|拒签|代签|驿站|代收|自提|待取|取件码|快递柜|未签收|待签收|未取件|待收货')
      .hasMatch(text)) {
    return null;
  }
  if (RegExp(r'^(交易已?关闭|订单已?关闭|已关闭|订单已?取消|已取消|取消成功|已退款|退款成功|全额退款成功|已退货|退货成功)$')
      .hasMatch(text)) {
    return OrderResolution.withdrawn;
  }
  if (RegExp(r'^(已签收|本人已?签收|买家已确认收货|已确认收货|已取件|已收货|快递已签收)$').hasMatch(text)) {
    return OrderResolution.delivered;
  }
  return null;
}

String _rowId(Map row) =>
    _text(row['id'] ?? row['orderId'] ?? row['bizOrderId']);
String _statusText(Map row) {
  final info = _map(row['statusInfo']);
  for (final v in [
    info?['text'],
    info?['statusText'],
    row['statusText'],
    row['tradeStatusText'],
    row['statusDesc']
  ]) {
    final value = _text(v);
    if (value.isNotEmpty) return value;
  }
  return '';
}

bool _physical(Map row) =>
    _text(row['bizType']) != '5000' &&
    _text(row['isVirtual']) != '1' &&
    row['isVirtual'] != true &&
    row['isVirtual'] != 'true' &&
    row['virtual'] != true;

RecentOrder? _parseOrder(Map row) {
  final id = _rowId(row);
  if (!RegExp(r'^[0-9]{5,40}$').hasMatch(id) || !_physical(row)) return null;
  final text = _statusText(row);
  if (RegExp('关闭|取消|未付款|未支付|待付款|等待买家付款|等待付款|已退货|交易失败|待支付|已拒收').hasMatch(text) ||
      (text.contains('退款') && !text.contains('部分'))) {
    return null;
  }
  final children = row['subOrders'];
  Map? item;
  if (children is List) {
    for (final sub in children.whereType<Map>()) {
      item = _map(sub['itemInfo']);
      if (item != null) break;
    }
  }
  item ??= _map(row['itemInfo']);
  final name =
      GoodsNameCleaner.clean(_text(item?['title'] ?? item?['itemTitle']));
  final image = normalizeImageUrl(_text(item?['pic'] ?? item?['picUrl']));
  return RecentOrder(id, name, image, TaobaoTraceParser.orderHasLogistics(row),
      _activePhase(text));
}

class RecentOrderPage {
  final List<RecentOrder> orders;
  final bool more;
  final int rowCount;
  final Map<String, OrderResolution> resolutions;
  final Set<String> rowIds;
  const RecentOrderPage(this.orders, this.more, this.rowCount,
      {this.resolutions = const {}, this.rowIds = const {}});

  /// Reject malformed/denied responses, rather than calling them "zero orders".
  static RecentOrderPage? parse(Object? value, int page) {
    final root = _map(value);
    if (root == null) return null;
    final ret = root['ret'];
    if (ret is List &&
        ret.isNotEmpty &&
        !ret.any((r) => _text(r).startsWith('SUCCESS'))) {
      return null;
    }
    if (ret is String && ret.isNotEmpty && !ret.startsWith('SUCCESS')) {
      return null;
    }
    final data = _map(root['data']);
    final result = _map(data?['result']);
    final inner = _map(data?['data']);
    final candidates = [
      _map(result?['data']),
      result,
      _map(inner?['result']),
      inner,
      data,
      _map(root['result']),
      root,
    ];
    Map? container;
    for (final obj in candidates.whereType<Map>()) {
      if (obj['mainOrders'] is List) {
        container = obj;
        break;
      }
    }
    if (container == null) return null;
    final rows = container['mainOrders'] as List;
    final verdicts = <String, OrderResolution>{};
    final ids = <String>{};
    for (final row in rows.whereType<Map>()) {
      final id = _rowId(row);
      if (!RegExp(r'^[0-9]{5,40}$').hasMatch(id)) continue;
      if (!ids.add(id)) {
        // Conflicting rows for the same purchase are not a final verdict.
        verdicts.remove(id);
        continue;
      }
      if (!_physical(row)) continue;
      final verdict = orderResolution(_statusText(row));
      if (verdict != null) verdicts[id] = verdict;
    }
    if (rows.isNotEmpty && ids.isEmpty) return null;
    final orders = rows
        .whereType<Map>()
        .map(_parseOrder)
        .whereType<RecentOrder>()
        .toList();
    bool? hasMore;
    for (final info in [
      container,
      _map(container['pageInfo']),
      _map(container['page']),
      _map(container['pageVO']),
      _map(container['pagination']),
      _map(result?['pageInfo']),
      _map(inner?['pageInfo']),
      _map(data?['pageInfo']),
      _map(root['pageInfo']),
      result,
      inner,
      data,
      root,
    ].whereType<Map>()) {
      final flag = info['hasNext'] ?? info['hasMore'] ?? info['hasNextPage'];
      if (flag == true || flag == 1 || flag == '1' || flag == 'true') {
        hasMore = true;
        break;
      }
      if (flag == false || flag == 0 || flag == '0' || flag == 'false') {
        hasMore = false;
        break;
      }
      final count =
          int.tryParse(_text(info['totalPage'] ?? info['totalPages']));
      if (count != null) {
        hasMore = page < count;
        break;
      }
    }
    // A short first page is not proof that pagination ended. With no page
    // metadata, probe once more; a repeat/empty response stops the feed.
    return RecentOrderPage(orders, hasMore ?? rows.isNotEmpty, rows.length,
        resolutions: verdicts, rowIds: ids);
  }
}

const int foregroundOrderPages = 12;
const int backgroundOrderPages = 3;

Stream<List<RecentOrder>> recentOrderPages(
  Future<RecentOrderPage?> Function(int) load, {
  required bool Function() cancelled,
  int limit = foregroundOrderPages,
  void Function(Map<String, OrderResolution>)? onResolutions,
  void Function()? onLimit,
}) async* {
  final seen = <String>{};
  for (var page = 1; page <= limit && !cancelled(); page++) {
    final batch = await load(page);
    if (cancelled()) return;
    if (batch == null) throw const FormatException('Order list unavailable');
    if (batch.rowCount == 0) break;
    final ids = {
      ...batch.rowIds,
      ...batch.orders.map((e) => e.orderId),
      ...batch.resolutions.keys
    };
    final freshIds = ids.difference(seen);
    if (freshIds.isEmpty) break;
    final decisions = Map.of(batch.resolutions)
      ..removeWhere((id, _) => !freshIds.contains(id));
    if (decisions.isNotEmpty) onResolutions?.call(decisions);
    final fresh = batch.orders.where((o) => seen.add(o.orderId)).toList();
    seen.addAll(ids);
    if (fresh.isNotEmpty) yield fresh;
    if (!batch.more || cancelled()) break;
    if (page == limit) onLimit?.call();
  }
}
