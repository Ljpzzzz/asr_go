package com.example.asrgo

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AsrControllerTest {

    private class FakeEngine : AsrEngine {
        var loaded = 0
        var released = 0
        var accepted = 0
        var finishResult = "done"
        var loadError: Throwable? = null
        override fun load() {
            loaded++
            loadError?.let { throw it }
        }
        override fun accept(samples: FloatArray, sampleRate: Int): String {
            accepted++
            return "t$accepted"
        }
        override fun finish(): String = finishResult
        override fun release() { released++ }
    }

    private class FakeCapture : AudioCapture {
        var onSamples: ((FloatArray, Int) -> Unit)? = null
        var onError: ((String) -> Unit)? = null
        var started = 0
        var stopped = 0
        override fun start(onSamples: (FloatArray, Int) -> Unit, onError: (String) -> Unit) {
            started++
            this.onSamples = onSamples
            this.onError = onError
        }
        override fun stop() { stopped++ }
        fun emit(sample: Float) { onSamples?.invoke(floatArrayOf(sample), 16000) }
    }

    @Test
    fun streamsTextAndFinishesOnStop() = runTest {
        val engine = FakeEngine()
        val capture = FakeCapture()
        val controller = AsrController(engine, capture, StandardTestDispatcher(testScheduler))
        controller.start()
        assertEquals(AsrState.Starting, controller.state.value)
        advanceUntilIdle()
        assertEquals(1, engine.loaded)
        assertEquals(1, capture.started)
        assertEquals(AsrState.Listening(""), controller.state.value)
        capture.emit(0.1f)
        capture.emit(0.2f)
        advanceUntilIdle()
        assertEquals(AsrState.Listening("t2"), controller.state.value)
        controller.stop()
        advanceUntilIdle()
        assertEquals(AsrState.Done("done"), controller.state.value)
        assertTrue(capture.stopped >= 1)
    }

    @Test
    fun loadFailureReportsFailed() = runTest {
        val engine = FakeEngine().apply { loadError = IllegalStateException("模型缺失") }
        val capture = FakeCapture()
        val controller = AsrController(engine, capture, StandardTestDispatcher(testScheduler))
        controller.start()
        advanceUntilIdle()
        assertEquals(AsrState.Failed("模型缺失"), controller.state.value)
    }

    @Test
    fun captureErrorReportsFailed() = runTest {
        val engine = FakeEngine()
        val capture = FakeCapture()
        val controller = AsrController(engine, capture, StandardTestDispatcher(testScheduler))
        controller.start()
        advanceUntilIdle()
        capture.onError?.invoke("未授予录音权限")
        advanceUntilIdle()
        assertEquals(AsrState.Failed("未授予录音权限"), controller.state.value)
    }

    @Test
    fun disposeReleasesEngineAndBlocksRestart() = runTest {
        val engine = FakeEngine()
        val capture = FakeCapture()
        val controller = AsrController(engine, capture, StandardTestDispatcher(testScheduler))
        controller.start()
        advanceUntilIdle()
        controller.dispose()
        advanceUntilIdle()
        assertEquals(1, engine.released)
        assertTrue(capture.stopped >= 1)
        controller.dispose()
        controller.start()
        advanceUntilIdle()
        assertEquals(1, engine.loaded)
        assertEquals(1, engine.released)
    }

    @Test
    fun restartAfterDoneCreatesFreshFlow() = runTest {
        val engine = FakeEngine()
        val capture = FakeCapture()
        val controller = AsrController(engine, capture, StandardTestDispatcher(testScheduler))
        controller.start()
        advanceUntilIdle()
        controller.stop()
        advanceUntilIdle()
        assertEquals(AsrState.Done("done"), controller.state.value)
        controller.start()
        advanceUntilIdle()
        assertEquals(2, engine.loaded)
        assertEquals(2, capture.started)
        assertEquals(AsrState.Listening(""), controller.state.value)
    }
}