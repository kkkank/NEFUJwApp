package com.lindajw.app.ui.tools

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lindajw.app.data.UrlPatternMatcher
import com.lindajw.app.data.UserScriptStore

/** 用户脚本管理面板：新增脚本、启用/停用与删除。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptManagerSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scripts by remember { UserScriptStore.scripts }
    var mode by remember { mutableIntStateOf(0) }
    var pasteText by remember { mutableStateOf("") }
    var urlText by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (!text.isNullOrBlank()) {
            UserScriptStore.add(UserScriptStore.create(text, "本地文件"))
            message = "已添加脚本"
        } else {
            message = "读取文件失败"
        }
    }

    fun addFromUrl() {
        val url = urlText.trim()
        if (url.isBlank()) {
            message = "请输入脚本 URL"
            return
        }
        message = "正在下载…"
        Thread {
            val result = runCatching {
                val conn = java.net.URL(url).openConnection()
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.getInputStream().bufferedReader().use { it.readText() }
            }
            Handler(Looper.getMainLooper()).post {
                result.onSuccess { text ->
                    if (text.isNotBlank()) {
                        UserScriptStore.add(UserScriptStore.create(text, url))
                        message = "已添加脚本"
                    } else {
                        message = "脚本内容为空"
                    }
                }.onFailure {
                    message = "下载失败：${it.message ?: "未知错误"}"
                }
            }
        }.start()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text("脚本管理", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (mode == 0) Button(onClick = { mode = 0 }) { Text("粘贴") }
                else OutlinedButton(onClick = { mode = 0 }) { Text("粘贴") }
                Spacer(Modifier.width(8.dp))
                if (mode == 1) Button(onClick = { mode = 1 }) { Text("本地文件") }
                else OutlinedButton(onClick = { mode = 1 }) { Text("本地文件") }
                Spacer(Modifier.width(8.dp))
                if (mode == 2) Button(onClick = { mode = 2 }) { Text("URL") }
                else OutlinedButton(onClick = { mode = 2 }) { Text("URL") }
            }
            Spacer(Modifier.height(12.dp))

            when (mode) {
                0 -> {
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it },
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        label = { Text("油猴脚本文本") },
                        maxLines = 8
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            if (pasteText.isBlank()) {
                                message = "请输入脚本内容"
                            } else {
                                UserScriptStore.add(UserScriptStore.create(pasteText, "粘贴"))
                                pasteText = ""
                                message = "已添加脚本"
                            }
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("添加") }
                }
                1 -> {
                    Text("选择本地 .js 或 .user.js 文件", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { fileLauncher.launch("*/*") }) { Text("选择文件") }
                }
                2 -> {
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("脚本 URL") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { addFromUrl() },
                        modifier = Modifier.align(Alignment.End)
                    ) { Text("下载并添加") }
                }
            }

            if (message.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            Text("已保存脚本（${scripts.size}）", style = MaterialTheme.typography.titleMedium)

            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                items(scripts, key = { it.id }) { script ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    script.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${script.source} · 规则 ${script.matches.size + script.includes.size}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val warnings = UrlPatternMatcher.warnings(script)
                                if (warnings.isNotEmpty()) {
                                    Text(
                                        warnings.first(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Switch(
                                checked = script.enabled,
                                onCheckedChange = { UserScriptStore.setEnabled(script.id, it) }
                            )
                            TextButton(onClick = { UserScriptStore.remove(script.id) }) { Text("删除") }
                        }
                    }
                }
            }
        }
    }
}
