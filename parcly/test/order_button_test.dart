import 'package:flutter_test/flutter_test.dart';
import 'package:pickup_app/core/parser/taobao_trace_parser.dart';

void main() {
  test('物流按钮在订单顶层而不是 statusInfo 里时也允许读取物流', () {
    expect(
        TaobaoTraceParser.orderHasLogistics({
          'statusInfo': {'text': '卖家已发货'},
          'operations': [
            {'id': 'viewLogistic', 'text': '查看物流'}
          ],
        }),
        isTrue);
  });
  test('子订单中的物流详情按钮也算有效入口', () {
    expect(
        TaobaoTraceParser.orderHasLogistics({
          'subOrders': [
            {
              'operations': [
                {'text': '物流详情'}
              ]
            }
          ],
        }),
        isTrue);
  });
  test('商品标题提到物流却没有物流按钮不能触发详情请求', () {
    expect(
        TaobaoTraceParser.orderHasLogistics({
          'subOrders': [
            {
              'itemInfo': {'title': '查看物流用标签纸'}
            }
          ],
        }),
        isFalse);
  });
}
