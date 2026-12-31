package com.example.asrgo

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import sherpa.capi.*

@OptIn(ExperimentalForeignApi::class)
class IosAsrEngine : AsrEngine {
    private var recognizer: CPointer<SherpaOnnxOnlineRecognizer>? = null
    private var stream: CPointer<SherpaOnnxOnlineStream>? = null
    private var committed = ""

    private val modelDir: String
        get() = (NSBundle.mainBundle.resourcePath ?: "") + "/models/${AsrModelFiles.DIR}"

    override fun load() {
        committed = ""
        val existing = recognizer
        if (existing != null) {
            stream?.let { SherpaOnnxOnlineStreamReset(existing, it) }
            return
        }
        memScoped {
            val config = alloc<SherpaOnnxOnlineRecognizerConfig>()
            config.feat_config.sample_rate = 16000
            config.feat_config.feature_dim = 80
            config.model_config.transducer.encoder = "$modelDir/${AsrModelFiles.ENCODER}".cstr.ptr
            config.model_config.transducer.decoder = "$modelDir/${AsrModelFiles.DECODER}".cstr.ptr
            config.model_config.transducer.joiner = "$modelDir/${AsrModelFiles.JOINER}".cstr.ptr
            config.model_config.tokens = "$modelDir/${AsrModelFiles.TOKENS}".cstr.ptr
            config.model_config.num_threads = 2
            config.model_config.provider = "cpu".cstr.ptr
            config.model_config.debug = 0
            config.decoding_method = "greedy_search".cstr.ptr
            config.max_active_paths = 4
            config.enable_endpoint = 1
            val r = SherpaOnnxCreateOnlineRecognizer(config.ptr) ?: error("模型初始化失败: $modelDir")
            recognizer = r
            stream = SherpaOnnxCreateOnlineStream(r) ?: error("识别流创建失败")
        }
    }

    override fun accept(samples: FloatArray, sampleRate: Int): String {
        val r = recognizer ?: error("模型未初始化")
        val s = stream ?: error("模型未初始化")
        if (samples.isNotEmpty()) {
            samples.usePinned { pinned ->
                SherpaOnnxOnlineStreamAcceptWaveform(s, sampleRate, pinned.addressOf(0), samples.size)
            }
        }
        while (SherpaOnnxIsOnlineStreamReady(r, s) != 0) SherpaOnnxDecodeOnlineStream(r, s)
        val text = currentText(r, s)
        if (SherpaOnnxOnlineStreamIsEndpoint(r, s) != 0) {
            committed += text
            SherpaOnnxOnlineStreamReset(r, s)
            return committed
        }
        return committed + text
    }

    override fun finish(): String {
        val r = recognizer ?: return committed
        val s = stream ?: return committed
        val silence = FloatArray(8000)
        silence.usePinned { pinned ->
            SherpaOnnxOnlineStreamAcceptWaveform(s, 16000, pinned.addressOf(0), silence.size)
        }
        SherpaOnnxOnlineStreamInputFinished(s)
        while (SherpaOnnxIsOnlineStreamReady(r, s) != 0) SherpaOnnxDecodeOnlineStream(r, s)
        committed += currentText(r, s)
        SherpaOnnxOnlineStreamReset(r, s)
        return committed
    }

    private fun currentText(r: CPointer<SherpaOnnxOnlineRecognizer>, s: CPointer<SherpaOnnxOnlineStream>): String {
        val result = SherpaOnnxGetOnlineStreamResult(r, s) ?: return ""
        val text = result.pointed.text?.toKString() ?: ""
        SherpaOnnxDestroyOnlineRecognizerResult(result)
        return text
    }

    override fun release() {
        stream?.let { SherpaOnnxDestroyOnlineStream(it) }
        stream = null
        recognizer?.let { SherpaOnnxDestroyOnlineRecognizer(it) }
        recognizer = null
        committed = ""
    }
}