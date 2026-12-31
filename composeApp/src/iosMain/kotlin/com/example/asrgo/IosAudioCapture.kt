package com.example.asrgo

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.get
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryRecord
import platform.AVFAudio.AVAudioSessionRecordPermissionGranted

@OptIn(ExperimentalForeignApi::class)
class IosAudioCapture : AudioCapture {
    private var engine: AVAudioEngine? = null

    override fun start(onSamples: (FloatArray, Int) -> Unit, onError: (String) -> Unit) {
        val session = AVAudioSession.sharedInstance()
        if (session.recordPermission != AVAudioSessionRecordPermissionGranted) {
            onError("请允许麦克风权限后重试")
            return
        }
        try {
            session.setCategory(AVAudioSessionCategoryRecord, null)
            session.setActive(true, null)
        } catch (t: Throwable) {
            onError(t.message ?: "音频会话初始化失败")
            return
        }
        val audioEngine = AVAudioEngine()
        audioEngine.inputNode.installTapOnBus(0u, 1024u, null) { buffer, _ ->
            val b = buffer ?: return@installTapOnBus
            val channel = b.floatChannelData?.get(0) ?: return@installTapOnBus
            val frames = b.frameLength.toInt()
            if (frames <= 0) return@installTapOnBus
            val samples = FloatArray(frames) { channel[it] }
            onSamples(samples, b.format.sampleRate.toInt())
        }
        audioEngine.prepare()
        if (!audioEngine.startAndReturnError(null)) {
            audioEngine.inputNode.removeTapOnBus(0u)
            onError("麦克风启动失败")
            return
        }
        engine = audioEngine
    }

    override fun stop() {
        val e = engine ?: return
        engine = null
        e.inputNode.removeTapOnBus(0u)
        e.stop()
        try {
            AVAudioSession.sharedInstance().setActive(false, null)
        } catch (_: Throwable) {
        }
    }
}