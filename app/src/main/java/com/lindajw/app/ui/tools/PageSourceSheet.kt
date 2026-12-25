package com.lindajw.app.ui.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 当前渲染后的 DOM，直接回传给 evaluateJavascript 回调。 */
private val DOM_JS = """
(function(){
  try { return document.documentElement.outerHTML || ''; }
  catch(e) { return '[读取失败] ' + (e && e.message || e); }
})()
""".trimIndent()

/** 带当前页面 Cookie 重新请求原始 HTML，结果写入 window 变量供轮询读取。 */
private val SOURCE_START_JS = """
(function(){
  window.__jwSrcDone = false;
  window.__jwSrcHtml = '';
  try{
    var x = new XMLHttpRequest();
    x.open('GET', location.href, true);
    x.withCredentials = true;
    x.onload = function(){
      window.__jwSrcHtml = (x.status>=200 && x.status<400) ? (x.responseText||'') : ('[HTTP '+x.status+'] '+(x.responseText||''));
      window.__jwSrcDone = true;
    };
    x.onerror = function(){ window.__jwSrcHtml = '[读取失败] 请求失败'; window.__jwSrcDone = true; };
    x.send();
  }catch(e){ window.__jwSrcHtml = '[读取失败] ' + (e && e.message || e); window.__jwSrcDone = true; }
})()
""".trimIndent()

/** 读取原始 HTML 请求结果，未完成返回 null。 */
private val SOURCE_POLL_JS = """
(function(){ return window.__jwSrcDone ? window.__jwSrcHtml : null; })()
""".trimIndent()

/** evaluateJavascript 回传的是 JSON 编码值，解出字符串。 */
internal fun decodeJsResult(result: String?): String {
    if (result == null || result == "null") return ""
    return runCatching {
        JSONObject("{\"v\":$result}").getString("v")
    }.getOrElse { result.trim('"') }
}

/** 开发者面板：查看并导出当前功能页的 DOM 或原始 HTML。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageSourceSheet(webView: WebView, title: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var mode by remember { mutableIntStateOf(0) }
    var html by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var requestSeq by remember { mutableIntStateOf(0) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val result = runCatching {
            context.contentResolver.openOutputStream(uri)?.use {
                it.write(html.toByteArray(Charsets.UTF_8))
            } ?: error("无法写入目标文件")
        }
        status = result.fold({ "已导出" }, { "导出失败：${it.message ?: "未知错误"}" })
    }

    fun applyResult(id: Int, result: String?) {
        if (id != requestSeq) return
        val text = decodeJsResult(result)
        html = text
        status = if (text.isEmpty()) "读取结果为空" else "已读取 ${text.length} 字符"
    }

    fun pollSource(id: Int, deadline: Long) {
        if (id != requestSeq) return
        webView.evaluateJavascript(SOURCE_POLL_JS) { result ->
            if (id != requestSeq) return@evaluateJavascript
            if (result == null || result == "null") {
                if (System.currentTimeMillis() < deadline) {
                    webView.postDelayed({ pollSource(id, deadline) }, 200)
                } else {
                    html = ""
                    status = "读取超时"
                }
            } else {
                applyResult(id, result)
            }
        }
    }

    fun load(m: Int) {
        requestSeq += 1
        val id = requestSeq
        html = ""
        status = "读取中…"
        if (m == 0) {
            webView.evaluateJavascript(DOM_JS) { result -> applyResult(id, result) }
        } else {
            webView.evaluateJavascript(SOURCE_START_JS) {
                pollSource(id, System.currentTimeMillis() + 15000)
            }
        }
    }

    LaunchedEffect(Unit) { load(0) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text("页面源码 / DOM", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                webView.url.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (mode == 0) Button(onClick = { mode = 0; load(0) }) { Text("当前 DOM") }
                else OutlinedButton(onClick = { mode = 0; load(0) }) { Text("当前 DOM") }
                Spacer(Modifier.width(8.dp))
                if (mode == 1) Button(onClick = { mode = 1; load(1) }) { Text("原始 HTML") }
                else OutlinedButton(onClick = { mode = 1; load(1) }) { Text("原始 HTML") }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { load(mode) }) { Text("重新读取") }
            }
            Spacer(Modifier.height(8.dp))
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 340.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        RoundedCornerShape(8.dp)
                    )
                    .horizontalScroll(rememberScrollState())
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp)
            ) {
                SelectionContainer {
                    Text(
                        html.ifBlank { "暂无内容" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row {
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("页面源码", html))
                        status = "已复制到剪贴板"
                    },
                    enabled = html.isNotBlank()
                ) { Text("复制") }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.getDefault()).format(Date())
                        val safeTitle = title.replace(Regex("[\\\\/:*?\"<>|]"), "_")
                        val label = if (mode == 0) "DOM" else "源码"
                        exportLauncher.launch("${safeTitle}-${label}-$stamp.html")
                    },
                    enabled = html.isNotBlank()
                ) { Text("导出 HTML") }
            }
        }
    }
}
