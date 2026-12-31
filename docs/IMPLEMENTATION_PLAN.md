# 实施计划 — OfflineAsr（KMP + CMP + sherpa-onnx 离线流式 ASR）

## 1. 目标与范围

1. 在 Android 与 iOS 上实现完全离线的流式语音识别（ASR），识别中文与日文。
2. 应用运行时不联网：Android 只申请 `RECORD_AUDIO`，不申请 `INTERNET`；iOS 只配置麦克风用途说明。
3. 模型与 native 库全部本地打包：Android 放入 APK assets，iOS 放入 app bundle。
4. 使用官方多语种流式模型 `sherpa-onnx-streaming-zipformer-ar_en_id_ja_ru_th_vi_zh-2025-02-10`（同时覆盖中文与日文）。
5. 交付可运行代码、依赖说明、构建与测试步骤、无网络验证方法。

## 2. 技术选型与依赖

1. UI 与业务共享：Kotlin Multiplatform + Compose Multiplatform（`composeApp/src/commonMain`）。
2. Android：`composeApp` Android application；依赖本地 AAR `third_party/sherpa-onnx/sherpa-onnx-2.0.4.aar`（含 4 个 ABI 的 JNI 与 Kotlin API）。
3. iOS：Kotlin/Native framework（`ComposeApp`，static）+ cinterop 绑定 `third_party/sherpa-onnx/SherpaOnnxC.xcframework`（含 `ios-arm64` 与 `ios-arm64_x86_64-simulator`，内嵌 onnxruntime）。
4. 模型：`prepareModel` 从官方 release 下载 `.tar.bz2`，抽取 int8 的 `encoder`/`joiner` 与 `decoder`、`tokens.txt`，放入 `models/asr/`。
5. 版本：sherpa-onnx 2.0.4；Gradle 8.11.1；JDK 17；Android `compileSdk`/`targetSdk` 以 `gradle/libs.versions.toml` 为准。

## 3. 模块与文件

1. 公共层（`commonMain`）：
   - `AsrApi.kt`：`AsrEngine`（`load`/`accept`/`finish`/`release`）、`AudioCapture`（`start`/`stop`）、`AsrProvider`、`AsrState`、`AsrModelFiles`。
   - `AsrController.kt`：状态机、音频分块入队、端点提交、启动/停止/释放。
   - `App.kt`：开始/停止按钮与识别文本展示。
2. Android（`androidMain`）：`AndroidAsrEngine.kt`（sherpa-onnx Kotlin API 从 assets 加载模型）、`AndroidAudioCapture.kt`（`AudioRecord` 16 kHz 单声道 PCM16 转 `FloatArray`）、`AndroidAsrProvider.kt`、`MainActivity.kt`。
3. iOS（`iosMain`）：`IosAsrEngine.kt`（cinterop 调用 C API，`SherpaOnnxOnlineStreamAcceptWaveform`/`DecodeOnlineStream`/`IsEndpoint`/`Reset`/`InputFinished`）、`IosAudioCapture.kt`（`AVAudioEngine` tap 取 `floatChannelData`）、`IosAsrProvider.kt`、`MainViewController.kt`。
4. 构建配置：根目录 `build.gradle.kts`（`prepareSherpaOnnx`、`prepareModel`）、`composeApp/build.gradle.kts`（Android/iOS target、cinterop、assets、依赖）、`gradle.properties`（含 `kotlin.mpp.enableCInteropCommonization=true`）、`composeApp/src/nativeInterop/cinterop/sherpa_onnx.def`、`iosApp/OfflineAsr.xcodeproj`。
5. 测试：`commonTest/.../AsrControllerTest.kt`（状态机 5 个用例）、`androidInstrumentedTest/.../AsrInstrumentedTest.kt`（读出内置 `test.wav` 识别并断言非空）。
6. 文档：`README.md`、本 `IMPLEMENTATION_PLAN.md`、`VERIFICATION_PLAN.md`。

## 4. 实施步骤

1. 搭建 KMP + CMP 工程骨架（`settings.gradle.kts`、版本目录、`composeApp` 模块、Android 入口与 iOS 入口）。
2. 定义公共接口与状态机（`AsrApi.kt`、`AsrController.kt`），编写 `commonTest` 覆盖状态转换与文本拼接。
3. 接入 Android sherpa-onnx AAR：`androidMain` 实现引擎与录音，Manifest 只声明 `RECORD_AUDIO`，`assets.srcDir(models)` 打包 `models/asr`。
4. 接入 iOS：准备 xcframework、编写 cinterop `.def` 与 `IosAsrEngine`/`IosAudioCapture`，Xcode 构建阶段把 `models/asr` 拷入 app bundle。
5. 实现准备任务：`prepareSherpaOnnx` 下载 AAR 与 xcframework，`prepareModel` 下载并解压模型、按 int8 优先抽取文件并写入 `SOURCE.txt`；资源任务在 merge assets / preBuild 前执行。
6. 本地准备产物：下载 AAR、xcframework、模型归档到 `third_party/downloads` 并解压/暂存；Windows 缺少 `bzip2` 时先解压 `.tar.bz2` 再生成 `.extracted` 标记。
7. 构建与验证：编译 Android、运行单元测试与真机 instrumented 测试、构建 APK 并检查资源与权限、飞行模式下在真机完成离线识别测试（详见 `VERIFICATION_PLAN.md`）。

## 5. 边界与风险

1. `.onnx` 模型解压后约 1 GB，APK 约 366 MB，属预期体积；可通过更小量化模型减小。
2. 多语种模型同时覆盖 zh/ja，但准确率可能低于单语专用模型；替换模型需同步修改 `AsrModelFiles` 与 `prepareModel`。
3. iOS 在本 Windows 主机无法编译，需在 macOS/Xcode 上首次构建验证 framework 嵌入、签名与模型路径。
4. 当前未做 VAD/热词，端点检测使用 sherpa-onnx 默认参数。