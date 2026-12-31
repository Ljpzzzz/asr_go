package com.example.asrgo

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

class AndroidAsrEngine(private val assets: AssetManager) : AsrEngine {
    private var recognizer: OnlineRecognizer? = null
    private var stream: OnlineStream? = null
    private var committed = ""

    override fun load() {
        committed = ""
        val existing = recognizer
        if (existing != null) {
            stream?.let { existing.reset(it) }
            return
        }
        val config = OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "${AsrModelFiles.DIR}/${AsrModelFiles.ENCODER}",
                    decoder = "${AsrModelFiles.DIR}/${AsrModelFiles.DECODER}",
                    joiner = "${AsrModelFiles.DIR}/${AsrModelFiles.JOINER}",
                ),
                tokens = "${AsrModelFiles.DIR}/${AsrModelFiles.TOKENS}",
                numThreads = 2,
                provider = "cpu",
                debug = false,
            ),
            decodingMethod = "greedy_search",
            enableEndpoint = true,
        )
        val r = OnlineRecognizer(assets, config)
        recognizer = r
        stream = r.createStream()
    }

    override fun accept(samples: FloatArray, sampleRate: Int): String {
        val r = recognizer ?: error("模型未初始化")
        val s = stream ?: error("模型未初始化")
        s.acceptWaveform(samples, sampleRate)
        while (r.isReady(s)) r.decode(s)
        val text = r.getResult(s).text
        if (r.isEndpoint(s)) {
            committed += text
            r.reset(s)
            return committed
        }
        return committed + text
    }

    override fun finish(): String {
        val r = recognizer ?: return committed
        val s = stream ?: return committed
        s.acceptWaveform(FloatArray(TailSilenceSamples), SAMPLE_RATE)
        s.inputFinished()
        while (r.isReady(s)) r.decode(s)
        committed += r.getResult(s).text
        r.reset(s)
        return committed
    }

    override fun release() {
        stream?.release()
        stream = null
        recognizer?.release()
        recognizer = null
        committed = ""
    }

    private companion object {
        const val SAMPLE_RATE = 16000
        const val TailSilenceSamples = 8000 // 0.5 s of silence to flush the streaming decoder
    }
}