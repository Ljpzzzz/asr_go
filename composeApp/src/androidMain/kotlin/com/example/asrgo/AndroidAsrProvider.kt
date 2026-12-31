package com.example.asrgo

import android.content.Context

class AndroidAsrProvider(private val context: Context) : AsrProvider {
    override fun createEngine(): AsrEngine = AndroidAsrEngine(context.assets)
    override fun createCapture(): AudioCapture = AndroidAudioCapture(context)
}