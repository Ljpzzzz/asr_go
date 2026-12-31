package com.example.asrgo

class IosAsrProvider : AsrProvider {
    override fun createEngine(): AsrEngine = IosAsrEngine()
    override fun createCapture(): AudioCapture = IosAudioCapture()
}