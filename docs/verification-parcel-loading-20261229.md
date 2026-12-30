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



## Root-domain Pages publication 2026-12-30

Root user site repository: https://github.com/moyy001/moyy001.github.io; live URL: https://moyy001.github.io/.

### Root-domain artefacts
- D:\xmu\SchedR-Pro\site\sitemap.xml: bytes=157; sha256=48265857C5679E3C9247E910D9415D9C1C309BA52104AE126D72943806D1EF14; first-line=<?xml version="1.0" encoding="UTF-8"?>
- D:\xmu\SchedR-Pro\site\robots.txt: bytes=70; sha256=1EE7676497BCD2F50CFB6C3AC0DF0004FFC2421D79DD198983A253B67DC4AD32; first-line=User-agent: *
- D:\xmu\moyy001.github.io-publish\index.html: bytes=17621; sha256=025EA398E23289B328BE282165333E0604F9F6314992759443975B0053DCF511; first-line=<!doctype html>
- D:\xmu\moyy001.github.io-publish\assets\clean\course.png: bytes=137482; sha256=F7D6A6707D573E42F2C272D0E0AEB19FC0A296033781F08F2C0441194396DDD0; binary-signature=89 50 4E 47 0D 0A 1A 0A
- D:\xmu\moyy001.github.io-publish\sitemap.xml: bytes=157; sha256=48265857C5679E3C9247E910D9415D9C1C309BA52104AE126D72943806D1EF14; first-line=<?xml version="1.0" encoding="UTF-8"?>
- D:\xmu\moyy001.github.io-publish\robots.txt: bytes=70; sha256=1EE7676497BCD2F50CFB6C3AC0DF0004FFC2421D79DD198983A253B67DC4AD32; first-line=User-agent: *

### Commands and exits
- Root repo commit 9d0a5a4 and push origin main: exit 0
- Source repo canonical sitemap/robots commit 58fb9db and push origin main: exit 0
- Browser root URL load and DOM verification: success

### Record read-back

## Pages canonical-path correction 2026-12-30

The source repository keeps its required project Pages canonical URL at https://moyy001.github.io/SchedR/; the separate user-site repository serves the shortened official URL https://moyy001.github.io/.

### Commands and exits
- Restore source sitemap.xml and robots.txt to project path: exit 0
- Commit b741156 and push origin main: exit 0
- Root user-site repository commit 9d0a5a4 already pushed: exit 0

### Record read-back

## Final deployment verification 2026-12-30

- SchedR project Pages run 20 (commit b741156): completed successfully.
- Root user-site Pages run 1 (commit 9d0a5a4): completed successfully.
- Live root DOM: hero=./assets/clean/course.png; frame=./assets/clean/course.png; naturalHeight=1484; old screenshot refs=0.
- Live project DOM: hero=./assets/clean/course.png; frame=./assets/clean/course.png; naturalHeight=1484; old screenshot refs=0.
- Live APK href unchanged: https://github.com/moyy001/SchedR/releases/download/v2.1.122/SchedR-v2.1.122-Android-arm64-v8a.apk

### Record read-back

## Legacy screenshot removal 2026-12-30

Deleted from both repositories; only site/assets/clean/*.png remains for the eight interface screenshots.

### Deleted artefacts
- course-hero.webp
- course.webp
- home.webp
- laundry.webp
- life.webp
- night.webp
- parcel.webp
- periods.webp
- theme.webp

### Commands and exits
- Explicit file deletion in source and root-site mirrors: exit 0
- node --check site/app.js: exit 0
- node --check site/catalog.js: exit 0
- git diff --check: exit 0
- Source commit 672d7ee and push origin main: exit 0
- Root-site commit 1b5576e and push origin main: exit 0

### Read-back
- Source site/assets top-level contains only meteor.png and share.png; clean/ contains 8 PNG screenshots.
- Root-site assets top-level contains only meteor.png and share.png; clean/ contains 8 PNG screenshots.

## Online deletion verification 2026-12-30

- Root URL https://moyy001.github.io/: HTTP 200.
- Project URL https://moyy001.github.io/SchedR/: HTTP 200.
- Root clean course PNG: HTTP 200, 137482 bytes.
- Project clean course PNG: HTTP 200, 137482 bytes.
- All 9 old screenshot URLs on both sites: HTTP 404 (18/18).
- SchedR Pages run 52763810710 for commit 672d7ee: completed successfully.
- Root-site Pages run 52763818076 for commit 1b5576e: completed successfully.

### Record read-back

## Website regression verification 2026-12-30 14:20 UTC

- Root and project HTML: HTTP 200; 8 clean screenshot references; 0 old WebP references; APK href unchanged.
- All 16 clean PNG requests: HTTP 200; every image is 720x1484 with expected bytes.
- style.css, app.js, catalog.js, robots.txt, sitemap.xml: HTTP 200 on both sites.
- 39 hash anchors checked on each site: missing=0.
- JavaScript binding tokens present: modeToggle, openShot, zoomBtn, choices.forEach, showImage, data-mode.
- Old screenshot URLs: 18/18 HTTP 404 across root and project sites.
- APK HEAD with redirects: HTTP 200.
- Local node --check app.js/catalog.js and git diff --check: exit 0.

### Record read-back

## Online byte-level image verification 2026-12-30 14:22 UTC

- All 8 clean PNG SHA-256 values from the root site match local files.
- All 8 clean PNG SHA-256 values from the project site match local files.
- 16/16 online image hashes match; no stale cached screenshot was served.

### Record read-back
