package com.example.asrgo

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.concurrent.Volatile

class AndroidAudioCapture(private val context: Context) : AudioCapture {
    @Volatile private var running = false
    private var thread: Thread? = null

    override fun start(onSamples: (FloatArray, Int) -> Unit, onError: (String) -> Unit) {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            onError("未授予录音权限")
            return
        }
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder: AudioRecord = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, CHUNK * 2 * 2),
            )
        } catch (t: Throwable) {
            onError(t.message ?: "麦克风初始化失败")
            return
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            onError("麦克风初始化失败")
            return
        }
        try {
            recorder.startRecording()
        } catch (t: Throwable) {
            recorder.release()
            onError(t.message ?: "麦克风启动失败")
            return
        }
        running = true
        thread = Thread {
            val buffer = ShortArray(CHUNK)
            try {
                while (running) {
                    val n = recorder.read(buffer, 0, buffer.size)
                    if (n > 0) {
                        onSamples(FloatArray(n) { buffer[it] / 32768f }, SAMPLE_RATE)
                    }
                }
            } catch (t: Throwable) {
                onError(t.message ?: "录音失败")
            } finally {
                try {
                    recorder.stop()
                } catch (_: Throwable) {
                }
                recorder.release()
            }
        }.also { it.start() }
    }

    override fun stop() {
        running = false
        val t = thread
        thread = null
        if (t != null && t !== Thread.currentThread()) t.join(1000)
    }

    private companion object {
        const val SAMPLE_RATE = 16000
        const val CHUNK = 1600
    }
}