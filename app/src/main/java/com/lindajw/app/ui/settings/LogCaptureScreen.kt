package com.lindajw.app.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lindajw.app.data.AppLog
import com.lindajw.app.data.AppSettings
import com.lindajw.app.ui.common.CaptionText

/** 开发者模式日志捕获页：实时展示本应用进程日志，支持暂停、复制、分享与清空。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogCaptureScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var autoScroll by remember { mutableStateOf(true) }

    fun logText(): String = AppLog.lines.joinToString("\n")

    fun toast(msg: String) {
        Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
    }


    LaunchedEffect(AppLog.lines.size, autoScroll) {
        if (autoScroll && AppLog.lines.isNotEmpty()) {
            listState.scrollToItem(AppLog.lines.lastIndex)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "日志捕获",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = { AppLog.clear() }) {
                        Text("清空")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            !AppSettings.captureLogEnabled.value -> "日志捕获已关闭 · ${AppLog.lines.size} 行"
                            AppLog.capturing -> "正在捕获 · ${AppLog.lines.size} 行"
                            else -> "已暂停 · ${AppLog.lines.size} 行"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    CaptionText("进程启动起记录本应用日志与闪退堆栈，保存在本机")
                }
                Text("自动滚动", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.padding(4.dp))
                Switch(
                    checked = autoScroll,
                    onCheckedChange = { autoScroll = it }
                )
            }
            AppLog.error?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerLowest,
                        RoundedCornerShape(12.dp)
                    )
            ) {
                if (AppLog.lines.isEmpty()) {
                    Text(
                        "等待日志输出…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(10.dp)
                    ) {
                        itemsIndexed(AppLog.lines) { _, line ->
                            val scheme = MaterialTheme.colorScheme
                            val color = when {
                                line.contains(" E ") || line.contains("FATAL EXCEPTION") ||
                                    line.contains(" W ") -> scheme.error
                                line.contains(" D ") || line.contains(" V ") -> scheme.onSurfaceVariant
                                else -> scheme.onSurface
                            }
                            Text(
                                line,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 14.sp,
                                color = color,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (AppLog.capturing) {
                    OutlinedButton(
                        onClick = { AppLog.stop() },
                        enabled = AppSettings.captureLogEnabled.value,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) { Text("暂停") }
                } else {
                    Button(
                        onClick = { AppLog.start() },
                        enabled = AppSettings.captureLogEnabled.value,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) { Text("继续") }
                }
                OutlinedButton(
                    enabled = AppLog.lines.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("应用日志", logText()))
                            toast("日志已复制到剪贴板")
                        }
                    }
                ) { Text("复制") }
                OutlinedButton(
                    enabled = AppLog.lines.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    onClick = {
                        val text = logText()
                        if (text.length > 400_000) {
                            toast("日志过长，请先复制或清空部分内容")
                        } else {
                            runCatching {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "NEFUJwApp 应用日志")
                                    putExtra(Intent.EXTRA_TEXT, text)
                                }
                                context.startActivity(Intent.createChooser(send, "分享日志"))
                            }.onFailure { toast("分享失败：${it.message ?: "无可用应用"}") }
                        }
                    }
                ) { Text("分享") }
                Spacer(Modifier.weight(1f))
                CaptionText("上限 ${AppLog.MAX_LINES} 行")
            }
        }
    }
}
