# OfflineAsr — KMP + CMP + sherpa-onnx 离线语音识别（iOS / Android）

## 1. 目标与验收

1. 在 Android 与 iOS 上完全离线运行流式语音识别（ASR），识别全过程在设备端完成。
2. 应用不申请网络权限（Android 仅 `RECORD_AUDIO`，iOS 仅麦克风用途说明），运行时不下载模型、不访问云端。
3. 模型资源在构建期下载并打包进安装包（Android assets / iOS app bundle），安装后无网络即可识别。
4. 识别模型：`sherpa-onnx-streaming-zipformer-ar_en_id_ja_ru_th_vi_zh-2025-02-10`（官方多语种流式 zipformer，支持中文与日文）。
5. 验收：两端在飞行模式（无 Wi-Fi / 蜂窝网络）下完成识别。

## 2. 项目结构

```
asr_go/
├─ build.gradle.kts                 # 根构建脚本：prepareSherpaOnnx / prepareModel 两个准备任务
├─ settings.gradle.kts, gradle.properties, gradle/libs.versions.toml, gradlew*
├─ composeApp/
│  ├─ build.gradle.kts              # KMP 模块：Android application + iOS framework (ComposeApp)
│  └─ src/
│     ├─ commonMain/kotlin/com/example/asrgo/
│     │  ├─ AsrApi.kt               # 公共 API：AsrEngine / AudioCapture / AsrProvider / AsrState / AsrModelFiles
│     │  ├─ AsrController.kt        # 公共控制器：状态机、分块入队、端点提交、启动/停止/释放
│     │  └─ App.kt                  # CMP 公共 UI（开始/停止按钮与识别文本）
│     ├─ commonTest/.../AsrControllerTest.kt
│     ├─ androidMain/
│     │  ├─ AndroidManifest.xml     # 仅 RECORD_AUDIO 权限
│     │  └─ kotlin/.../MainActivity.kt, AndroidAsrProvider.kt, AndroidAsrEngine.kt, AndroidAudioCapture.kt
│     ├─ androidInstrumentedTest/.../AsrInstrumentedTest.kt
│     ├─ iosMain/kotlin/com/example/asrgo/
│     │  ├─ MainViewController.kt, IosAsrProvider.kt, IosAsrEngine.kt, IosAudioCapture.kt
│     └─ nativeInterop/cinterop/sherpa_onnx.def
├─ iosApp/
│  ├─ Configuration/Config.xcconfig
│  ├─ OfflineAsr/                   # SwiftUI 入口、Info.plist（NSMicrophoneUsageDescription）
│  └─ OfflineAsr.xcodeproj/
├─ docs/
│  ├─ IMPLEMENTATION_PLAN.md        # 实施计划
│  └─ VERIFICATION_PLAN.md          # 验证计划
├─ models/asr/                      # 构建产物：encoder.onnx / decoder.onnx / joiner.onnx / tokens.txt / test.wav
└─ third_party/                     # 构建产物：AAR、SherpaOnnxC.xcframework、模型压缩包（已 gitignore）
```

1. 实施计划：[docs/IMPLEMENTATION_PLAN.md](docs/IMPLEMENTATION_PLAN.md)
2. 验证计划：[docs/VERIFICATION_PLAN.md](docs/VERIFICATION_PLAN.md)

## 3. 架构与数据流

1. `commonMain` 定义平台无关接口：`AsrEngine`（`load` / `accept` / `finish` / `release`）与 `AudioCapture`（`start` / `stop`），`AsrController` 负责状态机（`Idle/Starting/Listening/Done/Failed`）、音频分块队列与生命周期。
2. Android：`AndroidAudioCapture` 用 `AudioRecord`（16 kHz、单声道、PCM16）线程读取并转 `FloatArray`；`AndroidAsrEngine` 使用 sherpa-onnx AAR 的 Kotlin API，从 APK assets 加载 `asr/*.onnx` 与 `tokens.txt`。
3. iOS：`IosAudioCapture` 用 `AVAudioEngine` 在 inputNode 上 tap 取 `floatChannelData`；`IosAsrEngine` 通过 Kotlin/Native cinterop 调用动态库 `SherpaOnnxC`（C API），从 app bundle 的 `models/asr` 加载模型。
4. UI 使用 Compose Multiplatform 共享；Android 由 `MainActivity` 承载，iOS 由 `ComposeUIViewController` 承载。
5. 流式识别：每块音频 feed 后循环 `decode`；`isEndpoint` 为真时把当前文本追加到已提交文本并 `reset`；`finish` 时补喂 0.5 s 静音并 `inputFinished` 冲刷尾部结果；`release` 释放 native 资源。

## 4. 模型与依赖版本

1. sherpa-onnx：`2.0.4`。
2. Android 依赖：`third_party/sherpa-onnx/sherpa-onnx-2.0.4.aar`（官方 release 资产，含 4 ABI JNI 与 Kotlin API）。
3. iOS 依赖：`third_party/sherpa-onnx/SherpaOnnxC.xcframework`（来自 `sherpa-onnx-v2.0.4-ios-shared-onnxruntime-static.xcframework.zip`，含 `ios-arm64` 与 `ios-arm64_x86_64-simulator` 切片，内嵌 onnxruntime 动态库）。
4. 模型：`sherpa-onnx-streaming-zipformer-ar_en_id_ja_ru_th_vi_zh-2025-02-10`，官方流式多语种 zipformer；`prepareModel` 优先挑选 int8 的 encoder/decoder/joiner 并规范命名为 `encoder.onnx`、`decoder.onnx`、`joiner.onnx`，附带 `tokens.txt` 与测试音频 `test.wav`。
5. 构建工具：Kotlin 2.3.0、Compose Multiplatform 1.9.3、AGP 8.9.1、Gradle 8.11.1 Wrapper；Android compileSdk/targetSdk 36、minSdk 28、ABI arm64-v8a + x86_64；iOS 部署目标 16.0、arm64。

## 5. 模型资源打包方式

1. 根 `build.gradle.kts` 提供两个任务：`prepareSherpaOnnx`（下载并解压 AAR / xcframework）和 `prepareModel`（下载并解压模型 tar.bz2，写入 `models/asr/`）；下载内容缓存于 `third_party/downloads/`，已存在时跳过。
2. Android：`composeApp/build.gradle.kts` 把 `models/` 设为 `main.assets` 源目录，`merge*Assets` 依赖 `:prepareModel`；APK 内路径为 `assets/asr/{encoder.onnx,decoder.onnx,joiner.onnx,tokens.txt}`。
3. iOS：Xcode 工程 `Compile Kotlin Framework` 构建阶段依次执行 `:prepareSherpaOnnx :prepareModel :composeApp:embedAndSignAppleFrameworkForXcode`，随后把 `models/asr` 复制到 `$BUILT_PRODUCTS_DIR/$CONTENTS_FOLDER_PATH/models/asr`（即 `OfflineAsr.app/models/asr/...`）；`IosAsrEngine` 从 `NSBundle.mainBundle.resourcePath + "/models/asr"` 读取。
4. Android 通过 `androidMain` 的 `files(...)` 依赖直接引入 AAR；iOS 通过 Xcode 工程 `Frameworks` 阶段链接并 `Embed Frameworks` 嵌入 `SherpaOnnxC.xcframework`，Kotlin 侧 cinterop 从 xcframework 对应切片读取 `c-api.h`。

## 6. 依赖配置位置（关键代码）

1. `gradle/libs.versions.toml`：版本目录（Kotlin / CMP / AGP / AndroidX / Coroutines）。
2. `composeApp/build.gradle.kts`：Android application 配置、ABI 过滤、assets 源目录、iOS framework（`baseName = "ComposeApp"`、`isStatic = true`、`linkerOpts("-F<slice>", "-framework", "SherpaOnnxC")`）、cinterop 与各 sourceSet 依赖。
3. `composeApp/src/nativeInterop/cinterop/sherpa_onnx.def`：cinterop 定义（`package = sherpa.capi`、`headers = sherpa-onnx/c-api/c-api.h`）。
4. `iosApp/OfflineAsr.xcodeproj/project.pbxproj`：`FRAMEWORK_SEARCH_PATHS` 指向 `composeApp/build/xcode-frameworks/$(CONFIGURATION)/$(SDK_NAME)`，`OTHER_LDFLAGS` 含 `-framework ComposeApp`，`SherpaOnnxC.xcframework` 链接并嵌入；部署目标 16.0。
5. `iosApp/Configuration/Config.xcconfig`：`TEAM_ID`（真机签名必填）、`PRODUCT_NAME=OfflineAsr`、`PRODUCT_BUNDLE_IDENTIFIER=com.example.asrgo`。
6. `iosApp/OfflineAsr/Info.plist`：`NSMicrophoneUsageDescription`。
7. `composeApp/src/androidMain/AndroidManifest.xml`：仅 `android.permission.RECORD_AUDIO`，无 `INTERNET`。

## 7. 关键文件代码

1. 公共 API：`composeApp/src/commonMain/kotlin/com/example/asrgo/AsrApi.kt`、`AsrController.kt`、`App.kt`（完整源码见仓库文件）。
2. Android 实现：`composeApp/src/androidMain/kotlin/com/example/asrgo/{MainActivity,AndroidAsrProvider,AndroidAsrEngine,AndroidAudioCapture}.kt`。
3. iOS 实现：`composeApp/src/iosMain/kotlin/com/example/asrgo/{MainViewController,IosAsrProvider,IosAsrEngine,IosAudioCapture}.kt`。
4. 构建与资源准备：`build.gradle.kts`、`composeApp/build.gradle.kts`、`gradle/libs.versions.toml`、`settings.gradle.kts`。
5. 测试：`composeApp/src/commonTest/kotlin/com/example/asrgo/AsrControllerTest.kt`（控制器状态机 5 个用例）、`composeApp/src/androidInstrumentedTest/kotlin/com/example/asrgo/AsrInstrumentedTest.kt`（真机读取打包 wav 并识别）。

## 8. Android 构建与测试步骤（Windows / macOS / Linux）

1. 环境：JDK 17+、Android SDK（设置 `ANDROID_HOME` 或在根目录 `local.properties` 写 `sdk.dir=...`）。本项目已在 `local.properties` 配置；不在 PATH 的 JDK 可用 `JAVA_HOME` 指定。Windows 下 `prepareModel` 解压 `.tar.bz2` 需要 PATH 中有 `bzip2`（Git for Windows 自带，可将 `<Git>\usr\bin` 加入 PATH）。
2. 命令行（PowerShell，JDK 不在 PATH 时先设置）：
   ```powershell
   $env:JAVA_HOME = 'C:\Program Files\Java\jdk-17'
   .\gradlew.bat :composeApp:testDebugUnitTest            # 公共单元测试（5 个用例）
   .\gradlew.bat :composeApp:assembleDebug               # 构建 debug APK（会先下载 AAR 与模型）
   .\gradlew.bat :composeApp:connectedDebugAndroidTest   # 真机/模拟器 instrumented 测试
   .\gradlew.bat :composeApp:installDebug                # 安装到已连接设备
   ```
3. macOS/Linux 将 `gradlew.bat` 换成 `./gradlew`。
4. 首次构建的 `prepareSherpaOnnx` 与 `prepareModel` 需要网络下载（AAR 约 58 MB、xcframework 约 35 MB、模型约 259 MB 压缩包，解压后约 1 GB），之后可离线重复构建。
5. instrumented 测试说明：`AsrInstrumentedTest.recognizesBundledWavOnDevice` 从被测应用 assets 读取 `asr/test.wav`，使用官方 `WaveReader` 和 `OnlineRecognizer` 识别并断言结果非空。

## 9. iOS 构建与测试步骤（需 macOS + Xcode）

1. 环境：macOS、Xcode 16+、JDK 17+。本仓库在 Windows 上完成实现，iOS 侧首次编译需在 macOS 上验证。
2. 在 `iosApp/Configuration/Config.xcconfig` 填写 `TEAM_ID=<你的 Team ID>`（真机运行必需；模拟器可留空）。
3. 打开工程：`open iosApp/OfflineAsr.xcodeproj`；或命令行构建（示例为真机 Debug）：
   ```bash
   xcodebuild -project iosApp/OfflineAsr.xcodeproj -scheme OfflineAsr -configuration Debug \
     -destination 'generic/platform=iOS' -allowProvisioningUpdates build
   ```
   模拟器：`-destination 'platform=iOS Simulator,name=iPhone 16'`。
4. 构建阶段会自动执行 Gradle `:prepareSherpaOnnx :prepareModel :composeApp:embedAndSignAppleFrameworkForXcode`，并把 `models/asr` 拷入 app bundle。
5. 运行：Xcode 选择真机，首次启动允许麦克风权限；点击「开始识别」说话，「停止识别」结束并显示结果。
6. iOS 未配置 XCTest；在 macOS 上可按第 10 节做离线手工验证。

## 10. 无网络验证方法

1. Android 真机（推荐）：
   - 安装：`adb install -r composeApp/build/outputs/apk/debug/composeApp-debug.apk`；
   - 开启飞行模式并关闭 Wi-Fi：`adb shell cmd connectivity airplane-mode enable`、`adb shell svc wifi disable`；用 `adb shell ping -c 1 8.8.8.8` 确认不通（或 `adb shell dumpsys connectivity` 查看无默认网络）；
   - 授权麦克风后点击「开始识别」说话，等待文本出现，点击「停止识别」确认 `Done` 文本非空；
   - 也可以在断网状态下先安装测试包 `adb install -r composeApp/build/outputs/apk/androidTest/debug/composeApp-debug-androidTest.apk`（`connectedDebugAndroidTest` 结束后会卸载测试包），再执行 `adb shell am instrument -w com.example.asrgo.test/androidx.test.runner.AndroidJUnitRunner`，`recognizesBundledWavOnDevice` 通过即说明离线识别链路可用；
   - 可额外用 `adb logcat` 确认无网络请求、无下载行为；应用清单无 `INTERNET` 权限，即使有网络也无法访问。
2. iOS 真机：
   - 打开飞行模式并关闭 Wi-Fi（控制中心），确认 Safari 无法打开网页；
   - 运行应用、允许麦克风权限，点击「开始识别」说话并观察实时文本，点击「停止识别」得到最终文本；
   - 也可断开 Wi-Fi 后在 Xcode 设备窗口安装运行（Xcode 安装依赖数据线/USB 或本地网络，安装完成后开启飞行模式再验证）。
3. 离线保证：模型随安装包分发（Android assets、iOS bundle），代码中无任何网络库或网络权限；`sherpa-onnx` 推理仅使用本地 ONNX 模型与本地 `tokens.txt`。

## 11. 已知限制与后续建议

1. 该多语种 zipformer 为官方唯一同时包含中文与日文的流式模型，zh/ja 识别准确率可能低于专用单语模型；如需更高准确率可在 `prepareModel` 中替换为专用模型并同步修改 `AsrModelFiles`。
2. 模型解压后约 1 GB，APK/IPA 体积数百 MB；如需减小体积可改用更小量化模型。
3. 当前引擎未做 VAD/热词；端点检测依赖 sherpa-onnx 默认参数。
4. iOS 代码在 Windows 上无法编译验证，首次 macOS 构建需检查 Swift 与 Kotlin framework 导入、framework 嵌入签名与模型路径。
