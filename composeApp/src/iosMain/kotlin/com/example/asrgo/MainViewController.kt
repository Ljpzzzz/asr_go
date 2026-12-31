package com.example.asrgo

import androidx.compose.ui.window.ComposeUIViewController
import platform.AVFAudio.AVAudioSession
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController {
    AVAudioSession.sharedInstance().requestRecordPermission { _ -> }
    return ComposeUIViewController { App(IosAsrProvider()) }
}