# Android Lint 摘要（2026-12-28）

命令：`./gradlew :app:lintDebug`（在 ASCII 构建副本执行）
结果：**0 errors, 3 warnings**

警告项（非阻塞）：
1. `app/src/main/AndroidManifest.xml:17` — `android:allowBackup` 在 Android 12+ 弃用，建议补 `android:dataExtractionRules`。
2. `app/src/main/res/mipmap-anydpi-v26` — minSdk 26 时该目录限定符冗余。
3. `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` — 自适应图标缺少 `<monochrome>`。
