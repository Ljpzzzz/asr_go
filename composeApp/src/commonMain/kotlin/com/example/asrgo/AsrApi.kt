package com.example.asrgo

/** Platform streaming recognizer. All calls are serialized by [AsrController]. */
interface AsrEngine {
    fun load()
    fun accept(samples: FloatArray, sampleRate: Int): String
    fun finish(): String
    fun release()
}

interface AudioCapture {
    fun start(onSamples: (FloatArray, Int) -> Unit, onError: (String) -> Unit)
    fun stop()
}

interface AsrProvider {
    fun createEngine(): AsrEngine
    fun createCapture(): AudioCapture
}

sealed interface AsrState {
    data object Idle : AsrState
    data object Starting : AsrState
    data class Listening(val text: String) : AsrState
    data class Done(val text: String) : AsrState
    data class Failed(val message: String) : AsrState
}

/** File names staged into models/asr by the root `prepareModel` task. */
object AsrModelFiles {
    const val DIR = "asr"
    const val ENCODER = "encoder.onnx"
    const val DECODER = "decoder.onnx"
    const val JOINER = "joiner.onnx"
    const val TOKENS = "tokens.txt"
}