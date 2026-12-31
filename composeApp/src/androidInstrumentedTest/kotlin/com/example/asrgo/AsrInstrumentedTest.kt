package com.example.asrgo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.WaveReader
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AsrInstrumentedTest {
    @Test
    fun recognizesBundledWavOnDevice() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        assumeTrue("asr/test.wav missing; run prepareModel", assets.list(AsrModelFiles.DIR)?.contains("test.wav") == true)
        val wave = WaveReader.readWave(assets, "${AsrModelFiles.DIR}/test.wav")
        val recognizer = OnlineRecognizer(
            assets,
            OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = "${AsrModelFiles.DIR}/${AsrModelFiles.ENCODER}",
                        decoder = "${AsrModelFiles.DIR}/${AsrModelFiles.DECODER}",
                        joiner = "${AsrModelFiles.DIR}/${AsrModelFiles.JOINER}",
                    ),
                    tokens = "${AsrModelFiles.DIR}/${AsrModelFiles.TOKENS}",
                    numThreads = 2,
                    provider = "cpu",
                ),
                decodingMethod = "greedy_search",
                enableEndpoint = false,
            ),
        )
        val stream = recognizer.createStream()
        try {
            var offset = 0
            while (offset < wave.samples.size) {
                val end = minOf(offset + 1600, wave.samples.size)
                stream.acceptWaveform(wave.samples.copyOfRange(offset, end), wave.sampleRate)
                while (recognizer.isReady(stream)) recognizer.decode(stream)
                offset = end
            }
            stream.inputFinished()
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            val text = recognizer.getResult(stream).text
            assertTrue("empty recognition result", text.isNotBlank())
        } finally {
            stream.release()
            recognizer.release()
        }
    }
}