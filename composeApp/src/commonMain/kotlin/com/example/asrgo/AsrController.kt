package com.example.asrgo

import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AsrController(
    private val engine: AsrEngine,
    private val capture: AudioCapture,
    dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val _state = MutableStateFlow<AsrState>(AsrState.Idle)
    val state: StateFlow<AsrState> = _state.asStateFlow()

    private var job: Job? = null
    private var channel: Channel<AudioChunk>? = null
    @Volatile private var listening = false
    private var disposed = false

    fun start() {
        if (listening || disposed) return
        listening = true
        _state.value = AsrState.Starting
        val chunks = Channel<AudioChunk>(Channel.UNLIMITED)
        channel = chunks
        job = scope.launch {
            try {
                engine.load()
                _state.value = AsrState.Listening("")
                for (chunk in chunks) {
                    _state.value = AsrState.Listening(engine.accept(chunk.samples, chunk.sampleRate))
                }
                _state.value = AsrState.Done(engine.finish())
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                _state.value = AsrState.Failed(t.message ?: "识别失败")
            } finally {
                listening = false
            }
        }
        try {
            capture.start(
                onSamples = { samples, sampleRate -> chunks.trySend(AudioChunk(samples, sampleRate)) },
                onError = { message -> chunks.close(AsrException(message)) },
            )
        } catch (t: Throwable) {
            chunks.close(t)
        }
    }

    fun stop() {
        if (!listening) return
        try {
            capture.stop()
        } catch (_: Throwable) {
        }
        channel?.close()
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        listening = false
        try {
            capture.stop()
        } catch (_: Throwable) {
        }
        channel?.close()
        scope.launch {
            job?.cancelAndJoin()
            engine.release()
            scope.cancel()
        }
    }

    private data class AudioChunk(val samples: FloatArray, val sampleRate: Int)
    private class AsrException(message: String) : Exception(message)
}