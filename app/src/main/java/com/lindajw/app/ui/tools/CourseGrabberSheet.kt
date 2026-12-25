package com.lindajw.app.ui.tools

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lindajw.app.data.GrabberCats
import com.lindajw.app.data.GrabberConfig
import com.lindajw.app.data.GrabberNotifier
import com.lindajw.app.data.GrabberSettings
import kotlinx.coroutines.delay
import org.json.JSONObject

private data class GrabberTarget(
    val code: String,
    val teacher: String,
    val done: Boolean,
    val lastMsg: String
)

private data class GrabberLog(
    val seq: Long,
    val time: String,
    val type: String,
    val text: String
)

private data class GrabberRuntime(
    val running: Boolean = false,
    val round: Int = 0,
    val busy: Boolean = false,
    val armedAt: Long = 0L,
    val nextAt: Long = 0L,
    val flashUntil: Long = 0L,
    val targets: List<GrabberTarget> = emptyList()
)

/** 抢课助手原生控制面板：名单与参数由 Compose 持有，经 __NEFU_GRAB_NATIVE__ 驱动 WebView 引擎。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CourseGrabberSheet(
    webView: WebView,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var cfg by remember { mutableStateOf(GrabberSettings.config.value) }
    var runtime by remember { mutableStateOf(GrabberRuntime()) }
    var atTime by remember { mutableStateOf("") }
    val logs = remember { mutableStateListOf<GrabberLog>() }
    var lastSeq by remember { mutableLongStateOf(0L) }
    val logState = rememberLazyListState()
    val notifyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(context, "未授予通知权限，将以应用内提示代替", Toast.LENGTH_SHORT).show()
        }
    }

    fun pushConfig(value: GrabberConfig) {
        cfg = value
        GrabberSettings.update(value)
        val literal = JSONObject.quote(value.toJson())
        webView.evaluateJavascript(
            "window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.applyConfig($literal)",
            null
        )
    }

    LaunchedEffect(webView) {
        val initial = JSONObject.quote(GrabberSettings.config.value.toJson())
        webView.evaluateJavascript(
            "window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.applyConfig($initial)",
            null
        )
        while (true) {
            delay(500)
            webView.evaluateJavascript(
                "window.__NEFU_GRAB_NATIVE__?window.__NEFU_GRAB_NATIVE__.snapshot($lastSeq):null"
            ) { raw ->
                val text = decodeJsResult(raw)
                if (text.isBlank() || text == "null") return@evaluateJavascript
                val obj = runCatching { JSONObject(text) }.getOrNull() ?: return@evaluateJavascript
                val st = obj.optJSONObject("state") ?: return@evaluateJavascript
                val arr = st.optJSONArray("targets")
                val targets = mutableListOf<GrabberTarget>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        targets.add(
                            GrabberTarget(
                                code = o.optString("code"),
                                teacher = o.optString("teacher"),
                                done = o.optBoolean("done"),
                                lastMsg = o.optString("lastMsg")
                            )
                        )
                    }
                }
                runtime = GrabberRuntime(
                    running = st.optBoolean("running"),
                    round = st.optInt("round"),
                    busy = st.optBoolean("busy"),
                    armedAt = st.optLong("armedAt"),
                    nextAt = st.optLong("nextAt"),
                    flashUntil = st.optLong("flashUntil"),
                    targets = targets
                )
                val logsArr = obj.optJSONArray("logs")
                if (logsArr != null) {
                    for (i in 0 until logsArr.length()) {
                        val o = logsArr.optJSONObject(i) ?: continue
                        logs.add(
                            GrabberLog(
                                seq = o.optLong("seq"),
                                time = o.optString("time"),
                                type = o.optString("type"),
                                text = o.optString("text")
                            )
                        )
                        lastSeq = o.optLong("seq")
                    }
                    while (logs.size > 200) logs.removeAt(0)
                }
                val addsArr = obj.optJSONArray("adds")
                if (addsArr != null && addsArr.length() > 0) {
                    val current = GrabberSettings.config.value
                    val merged = current.targets.lines().toMutableList()
                    for (i in 0 until addsArr.length()) {
                        val line = addsArr.optString(i)
                        if (line.isNotBlank() && !merged.contains(line)) merged.add(line)
                    }
                    pushConfig(current.copy(targets = merged.joinToString("\n")))
                    webView.evaluateJavascript("window.__NEFU_GRAB_NATIVE__.consumeAdds()", null)
                }
                val noticesArr = obj.optJSONArray("notices")
                if (noticesArr != null && noticesArr.length() > 0) {
                    for (i in 0 until noticesArr.length()) {
                        val o = noticesArr.optJSONObject(i) ?: continue
                        val title = o.optString("title")
                        val body = o.optString("body")
                        if (!GrabberNotifier.notify(context, title, body)) {
                            Toast.makeText(context, "$title：$body", Toast.LENGTH_LONG).show()
                        }
                    }
                    webView.evaluateJavascript("window.__NEFU_GRAB_NATIVE__.consumeNotices()", null)
                }
            }
        }
    }

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) logState.animateScrollToItem(logs.lastIndex)
    }

    BackHandler(enabled = true) { onDismiss() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    GrabberIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("抢课助手", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭") }
            }

            val now = System.currentTimeMillis()
            val (statusText, statusColor) = when {
                now < runtime.flashUntil -> "🎉 选课成功！" to MaterialTheme.colorScheme.primary
                runtime.armedAt > 0 -> "⏰ 定时待命 · 剩余 ${((runtime.armedAt - now) / 1000).coerceAtLeast(0)}s" to MaterialTheme.colorScheme.tertiary
                runtime.running && runtime.busy -> "执行中 · 第${runtime.round}轮 · ${runtime.targets.count { it.done }}/${runtime.targets.size} 已选" to MaterialTheme.colorScheme.primary
                runtime.running -> "第${runtime.round}轮 · ${runtime.targets.count { it.done }}/${runtime.targets.size} 已选 · 下一轮 %.1fs".format(
                    ((runtime.nextAt - now) / 1000.0).coerceAtLeast(0.0)
                ) to MaterialTheme.colorScheme.primary
                else -> "待机 · ${runtime.targets.size} 门目标" to MaterialTheme.colorScheme.outline
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        Modifier.size(10.dp).background(statusColor, CircleShape)
                    )
                    Text(statusText, style = MaterialTheme.typography.bodyMedium, color = statusColor)
                }
            }

            OutlinedTextField(
                value = cfg.targets,
                onValueChange = { pushConfig(cfg.copy(targets = it)) },
                label = { Text("特征名单（每行：编码 或 编码|教师）") },
                placeholder = { Text("B00000000\nB00000000|教师关键字") },
                supportingText = { Text("行序即优先级，编辑后立即生效；列表行尾「⚡加入」可同步到此") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )

            Text("扫描类别", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GrabberCats.ALL.forEach { id ->
                    val selected = id in cfg.cats
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val next = if (selected) cfg.cats - id else cfg.cats + id
                            pushConfig(cfg.copy(cats = next))
                        },
                        label = { Text(GrabberCats.NAMES.getValue(id), fontSize = 13.sp) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = cfg.interval.toString(),
                    onValueChange = { v ->
                        val n = v.toIntOrNull()
                        if (n != null) pushConfig(cfg.copy(interval = n.coerceIn(800, 60000)))
                    },
                    label = { Text("间隔(ms)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = cfg.lead.toString(),
                    onValueChange = { v ->
                        val n = v.toIntOrNull()
                        if (n != null) pushConfig(cfg.copy(lead = n.coerceIn(0, 60000)))
                    },
                    label = { Text("提前(ms)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = atTime,
                onValueChange = { atTime = it },
                label = { Text("定时时间（HH:mm）") },
                placeholder = { Text("13:00") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        if (atTime.isBlank()) {
                            Toast.makeText(context, "请先填写定时时间，如 13:00", Toast.LENGTH_SHORT).show()
                        } else {
                            webView.evaluateJavascript(
                                "window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.arm(${JSONObject.quote(atTime)})",
                                null
                            )
                        }
                    },
                    enabled = runtime.armedAt == 0L,
                    modifier = Modifier.weight(1f)
                ) { Text("定时开抢") }
                OutlinedButton(
                    onClick = {
                        webView.evaluateJavascript("window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.cancelArm()", null)
                    },
                    enabled = runtime.armedAt > 0L,
                    modifier = Modifier.weight(1f)
                ) { Text("取消定时") }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchRow("选完自动停", cfg.stopOnDone) { pushConfig(cfg.copy(stopOnDone = it)) }
                SwitchRow("允许冲突", cfg.conflict) { pushConfig(cfg.copy(conflict = it)) }
                SwitchRow("选课成功通知", cfg.notify) { checked ->
                    pushConfig(cfg.copy(notify = checked))
                    if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifyPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        webView.evaluateJavascript("window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.start()", null)
                    },
                    enabled = !runtime.running,
                    modifier = Modifier.weight(2f)
                ) { Text("▶ 开始抢课") }
                Button(
                    onClick = {
                        webView.evaluateJavascript("window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.stop()", null)
                    },
                    enabled = runtime.running || runtime.armedAt > 0L,
                    modifier = Modifier.weight(1f)
                ) { Text("■ 停止") }
            }

            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("运行日志", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    logs.clear()
                    lastSeq = 0L
                    webView.evaluateJavascript("window.__NEFU_GRAB_NATIVE__&&window.__NEFU_GRAB_NATIVE__.clearLog()", null)
                }) { Text("清空") }
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(10.dp)
            ) {
                LazyColumn(
                    state = logState,
                    modifier = Modifier.fillMaxWidth().height(180.dp).padding(8.dp)
                ) {
                    items(logs, key = { it.seq }) { line ->
                        val color = when (line.type) {
                            "ok" -> MaterialTheme.colorScheme.primary
                            "err" -> MaterialTheme.colorScheme.error
                            "warn" -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = "[${line.time}] ${line.text}",
                            color = color,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                "按设定间隔查询目标课程并提交；连续 5 轮查询失败自动停止；请保持应用在前台运行。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "免责声明：此部分涉及教务接口调用，仅用于技术学习与交流，请勿用于正式选课环节；" +
                    "由此造成的一切后果由使用者本人自行承担，与开发者及本应用无关，并请遵守所在学校教务系统的使用规定。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
