# 验证计划 — OfflineAsr（KMP + CMP + sherpa-onnx 离线流式 ASR）

## 1. 验证目标

1. 代码可编译、单元测试通过、APK 可构建且内置模型资源。
2. APK 不包含 `INTERNET` 权限，仅包含 `RECORD_AUDIO`。
3. 在真机断网（飞行模式 + 关闭 Wi-Fi）条件下完成设备端流式识别测试。
4. 给出 iOS 在 macOS 上的对应验证步骤与已知限制。

## 2. 验证环境

1. 主机：Windows；JDK 17（`JAVA_HOME=D:\Program Files\Java\jdk-17`）、Android SDK（`ANDROID_HOME=D:\SDK`）。
2. Android 设备：vivo V2445A（Android 15），序列号 `10AFAA0HH6005G4`，USB 调试连接。
3. 构建工具：项目本地 Gradle `third_party/gradle/gradle-8.11.1/bin/gradle.bat`（wrapper 仍指向官方地址；本机直连官方下载较慢）。
4. 前置资源：`third_party/sherpa-onnx`（AAR + xcframework）与 `models/asr`（encoder/decoder/joiner/tokens/test.wav）已就绪。

## 3. 验证步骤

1. 单元测试（JVM）：执行 `:composeApp:testDebugUnitTest`，预期 `commonTest` 5 个用例全部通过。
2. Android 编译：执行 `:composeApp:compileDebugKotlinAndroid`，预期 `BUILD SUCCESSFUL`。
3. APK 构建：执行 `:composeApp:assembleDebug`，预期产出 `composeApp/build/outputs/apk/debug/composeApp-debug.apk`。
4. APK 核对：
   - 列出包内 `assets/asr/`，确认 `encoder.onnx`、`decoder.onnx`、`joiner.onnx`、`tokens.txt`、`test.wav` 存在。
   - 执行 `aapt dump permissions`，确认只有 `RECORD_AUDIO`（及 AndroidX 自动声明的 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`），无 `INTERNET`。
5. 真机 instrumented 测试：执行 `:composeApp:connectedDebugAndroidTest`，预期 `AsrInstrumentedTest.recognizesBundledWavOnDevice` 通过。
6. 无网络验证：
   - 开启飞行模式并关闭 Wi-Fi：`adb shell cmd connectivity airplane-mode enable`、`adb shell svc wifi disable`。
   - 确认断网：`adb shell ping -c 1 -W 2 8.8.8.8` 返回 `Network is unreachable`。
   - 先安装测试包 `adb install -r composeApp/build/outputs/apk/androidTest/debug/composeApp-debug-androidTest.apk`（`connectedDebugAndroidTest` 结束后会卸载测试包），再执行 `adb shell am instrument -w com.example.asrgo.test/androidx.test.runner.AndroidJUnitRunner`，预期 `OK (1 test)`。
   - 恢复网络：`adb shell cmd connectivity airplane-mode disable`、`adb shell svc wifi enable`，确认 `airplane_mode_on=0`、`wifi_on=1`。
7. 手工 UI 验证（可选）：安装并启动应用，允许麦克风权限，飞行模式下点击「开始识别」说中文/日文，点击「停止识别」查看最终文本。
8. iOS 验证（需 macOS）：在 Xcode 打开 `iosApp/OfflineAsr.xcodeproj`，配置 Team 后构建；构建阶段应执行 `:prepareSherpaOnnx :prepareModel :composeApp:embedAndSignAppleFrameworkForXcode` 并复制 `models/asr` 到 app bundle；真机开启飞行模式后按第 7 步手工验证。

## 4. 已执行结果（2026-12-31）

1. `:composeApp:testDebugUnitTest`：`BUILD SUCCESSFUL`，5 个用例通过。
2. `:composeApp:assembleDebug`：`BUILD SUCCESSFUL`，APK 大小 366,210,335 字节。
3. APK 核对：`assets/asr/{encoder,decoder,joiner}.onnx`、`tokens.txt`、`test.wav`、`SOURCE.txt` 均在包内；权限清单无 `INTERNET`。
4. `:composeApp:connectedDebugAndroidTest`：`Tests 1/1 completed (0 skipped) (0 failed)`。
5. 飞行模式断网验证：`ping` 返回 `Network is unreachable`；`am instrument` 输出 `OK (1 test)`，用时 16.409 s；随后已恢复网络（`airplane_mode_on=0`、`wifi_on=1`）。
6. iOS：本机 Windows 无法编译，未执行，仅保留 macOS 验证步骤。

## 5. 失败判据与处理

1. 单测失败：检查 `AsrController` 状态转换与文本拼接逻辑，修复后重跑全部单测。
2. APK 缺资源或权限异常：检查 `composeApp/build.gradle.kts` 的 `assets.srcDir`、`prepareModel` 与 `AndroidManifest.xml`。
3. 真机测试失败：检查模型文件大小/完整性、设备 ABI（arm64-v8a/x86_64）、logcat 中 sherpa-onnx 加载错误与麦克风权限。
4. 离线测试失败：确认断网生效且未误调用网络；若仅测试包缺失则重新安装测试 APK 后重试。