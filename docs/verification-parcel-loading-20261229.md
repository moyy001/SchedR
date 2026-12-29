# Parcel loading verification
Date: 2026-12-29 UTC
Change: bound connector auth/cancel waits and force a final native snapshot readback.

## Artefacts
- D:\xmu\SchedR-Pro\app\src\main\java\com\aggapp\app\ui\ParclyEngine.kt | bytes=10601 | sha256=D7F7BEC804364F26CFDB1E507C8C2AF0FFD05BFD9C417A14CA23C48DB13F03CB | firstLine=package com.aggapp.app.ui
- D:\xmu\SchedR-Pro\parcly\lib\platform\connectors\connector_manager.dart | bytes=13018 | sha256=C7CC3B12BC3A30000A0D987D8F1498F8E4661CB851C5B43C887119E5D2297D36 | firstLine=/// 平台连接管理器 - 仅调度真实已绑定平台同步并汇总数据流
- D:\xmu\SchedR-Pro\parcly\test\recent_order_feed_test.dart | bytes=24980 | sha256=DB8FF47DAE8AF123D87CB630CCBD071B87FA8E5A76A5CD4ED3C79D82703C17CB | firstLine=import 'dart:async';
- D:\xmu\SchedR-Live-2.1.102\life-106\pro113\campus279\personal\app\src\main\java\com\aggapp\app\ui\ParclyEngine.kt | bytes=10601 | sha256=D7F7BEC804364F26CFDB1E507C8C2AF0FFD05BFD9C417A14CA23C48DB13F03CB | firstLine=package com.aggapp.app.ui
- D:\xmu\SchedR-Live-2.1.102\life-106\pro113\campus279\personal\parcly\lib\platform\connectors\connector_manager.dart | bytes=13018 | sha256=C7CC3B12BC3A30000A0D987D8F1498F8E4661CB851C5B43C887119E5D2297D36 | firstLine=/// 平台连接管理器 - 仅调度真实已绑定平台同步并汇总数据流
- D:\xmu\SchedR-Live-2.1.102\life-106\pro113\campus279\personal\parcly\test\recent_order_feed_test.dart | bytes=24980 | sha256=DB8FF47DAE8AF123D87CB630CCBD071B87FA8E5A76A5CD4ED3C79D82703C17CB | firstLine=import 'dart:async';

- D:\xmu\SchedR-Pro\app\src\test\java\com\aggapp\app\ui\OrderBoardTest.kt | bytes=7061 | sha256=AEC2D2FA21BC7E2954908CE8A5F0EB78F55B15C180923976A7E72BAE25CCE4CE | firstLine=package com.aggapp.app.ui

## Commands and results
- `git diff --check` (D:\xmu\SchedR-Pro) -> exit 0; no output.
- `flutter test test/recent_order_feed_test.dart` (D:\xmu\SchedR-Pro\parcly) -> exit 1; provider environment has no `flutter` executable.
- `JAVA_HOME=D:\diannao\https\_re_tools\jdk\jdk-25.0.5+8 ./gradlew :app:testPreviewUnitTest --tests com.aggapp.app.ui.OrderBoardTest --tests com.aggapp.app.ui.SharedIdentityTest` -> exit 1; Gradle 8.14.3 distribution download timed out at downloads.gradle.org.
- `git commit -m "fix(parcel): always settle sync loading state"` -> exit 0; commit 6f01384.
- `git commit -m "test(parcel): cover loading snapshot transition"` -> exit 0; commit 796c5ba.
- `git push origin main` (D:\xmu\SchedR-Pro) -> exit 1; GitHub `github.com:443` connection failed after 21133 ms.

## Read-back
recordFirstLine=# Parcel loading verification


