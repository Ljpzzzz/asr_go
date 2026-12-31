package com.example.asrgo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun App(provider: AsrProvider) {
    val controller = remember { AsrController(provider.createEngine(), provider.createCapture()) }
    val state by controller.state.collectAsState()
    DisposableEffect(Unit) {
        onDispose { controller.dispose() }
    }

    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("离线语音识别", style = MaterialTheme.typography.headlineSmall)
                Text("sherpa-onnx 流式模型（中文 / 日文）", style = MaterialTheme.typography.bodySmall)
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    when (val s = state) {
                        is AsrState.Listening -> Text(s.text.ifEmpty { "正在聆听…" }, fontSize = 24.sp)
                        is AsrState.Done -> Text(s.text.ifEmpty { "未识别到语音" }, fontSize = 24.sp)
                        is AsrState.Failed -> Text(s.message, color = MaterialTheme.colorScheme.error)
                        AsrState.Starting -> Text("模型加载中…")
                        AsrState.Idle -> Text("点击下方按钮开始识别")
                    }
                }
                Button(
                    onClick = {
                        if (state is AsrState.Listening) controller.stop() else controller.start()
                    },
                    enabled = state !is AsrState.Starting,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    Text(if (state is AsrState.Listening) "停止识别" else "开始识别", fontSize = 18.sp)
                }
            }
        }
    }
}