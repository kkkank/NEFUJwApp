package com.lindajw.app.ui.common

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lindajw.app.model.TermOption

/** 下拉筛选 Chip：显示当前选中项，点击弹出选项菜单。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionChip(
    fallbackLabel: String,
    options: List<TermOption>?,
    current: String,
    onSelect: (String) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val label = options?.firstOrNull { it.value == current }?.label
        ?: current.ifBlank { fallbackLabel }
    Box {
        FilterChip(
            selected = false,
            enabled = !options.isNullOrEmpty(),
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options?.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o.label) },
                    onClick = {
                        open = false
                        onSelect(o.value)
                    }
                )
            }
        }
    }
}

/** 横向滚动的筛选 Chip 行。 */
@Composable
fun FilterChipsRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

/** 关键词输入框与查询按钮行。 */
@Composable
fun FilterSearchBar(
    keyword: String,
    onKeyword: (String) -> Unit,
    label: String,
    enabled: Boolean,
    onQuery: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = keyword,
            onValueChange = onKeyword,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                if (!enabled) return@KeyboardActions
                focusManager.clearFocus()
                onQuery()
            })
        )
        Spacer(Modifier.width(8.dp))
        Button(onClick = {
            focusManager.clearFocus()
            onQuery()
        }, enabled = enabled) {
            Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text("查询")
        }
    }
}

/** 原生查询页顶栏：返回、标题、刷新与数据存在时的顶部进度条。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubPageTopBar(
    title: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    loading: Boolean,
    hasData: Boolean
) {
    Column {
        TopAppBar(
            modifier = Modifier.zIndex(1f),
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            title = { Text(title, maxLines = 1) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            actions = {
                IconButton(onClick = onRefresh, enabled = !loading) {
                    Icon(Icons.Filled.Refresh, contentDescription = "刷新")
                }
            }
        )
        if (loading && hasData) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/** 缓存与后台更新状态条：后台刷新显示进度，缓存态显示手动刷新提示。 */
@Composable
fun CacheStatusBanner(
    fromCache: Boolean,
    loading: Boolean,
    cachedHint: String,
    visible: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (!visible) return
    val text = when {
        fromCache && loading -> "后台正在更新，当前显示本地缓存"
        fromCache -> cachedHint
        loading -> "正在刷新…"
        else -> return
    }
    Row(
        modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp)
        } else {
            Icon(
                Icons.Filled.Info,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(6.dp))
        CaptionText(text)
    }
}

/** 登录过期提示条，点击重新登录并刷新当前页面。 */
@Composable
fun LoginExpiredHint(onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        TextButton(onClick = onClick) {
            Text(
                "登录已过期，当前显示本地缓存 · 点击刷新重新登录",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/** 查询页状态提示区：错误、缓存/后台更新与登录过期提示。 */
@Composable
fun QueryStateNotices(
    error: String?,
    fromCache: Boolean,
    loading: Boolean,
    cachedHint: String,
    loginExpired: Boolean,
    onRelogin: () -> Unit
) {
    if (error != null) {
        Text(
            error,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
    }
    CacheStatusBanner(fromCache = fromCache, loading = loading, cachedHint = cachedHint)
    if (loginExpired) LoginExpiredHint(onClick = onRelogin)
}

/** 统计卡：标签、主值与可选排名，配色跟随 MD3 角色色。 */
@Composable
fun StatCard(
    label: String,
    value: String,
    rank: String = "",
    index: Int = 0,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = statContainer(index))
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (rank.isNotBlank()) {
                Text(rank, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** 课程条目卡片：突出课程名与右侧主值，其余字段按表头顺序展示。 */
@Composable
fun CourseEntryCard(
    headers: List<String>,
    row: List<String>,
    nameHeader: String,
    highlightHeader: String,
    highlightFormat: (String) -> String = { it },
    highlightStyle: androidx.compose.ui.text.TextStyle? = null,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    shape: Shape = CardDefaults.shape,
    colors: CardColors = CardDefaults.cardColors()
) {
    val nameIdx = headers.indexOf(nameHeader)
    val highlightIdx = headers.indexOf(highlightHeader)
    val name = row.getOrNull(nameIdx).orEmpty()
    val highlight = row.getOrNull(highlightIdx).orEmpty()
    val emphasisStyle = highlightStyle ?: MaterialTheme.typography.titleMedium
    val body: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (highlight.isNotBlank()) {
                    Text(highlightFormat(highlight), style = emphasisStyle, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(6.dp))
            CourseFieldRows(headers, row, nameIdx, highlightIdx)
            trailing?.invoke()
        }
    }
    if (onClick != null) {
        Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = shape, colors = colors, content = body)
    } else {
        Card(modifier = Modifier.fillMaxWidth(), shape = shape, colors = colors, content = body)
    }
}

/** 统计卡配色，跟随 MD3 角色色。 */
@Composable
fun statContainer(index: Int): Color = when (index) {
    0 -> MaterialTheme.colorScheme.primaryContainer
    1 -> MaterialTheme.colorScheme.secondaryContainer
    2 -> MaterialTheme.colorScheme.tertiaryContainer
    else -> MaterialTheme.colorScheme.surfaceVariant
}

/** 卡片内除突出字段外的键值对明细行。 */
@Composable
fun CourseFieldRows(headers: List<String>, row: List<String>, vararg skip: Int) {
    for (i in headers.indices) {
        if (i in skip) continue
        val v = row.getOrNull(i).orEmpty()
        if (v.isBlank()) continue
        Row(Modifier.padding(top = 2.dp)) {
            CaptionText("${headers[i]}：")
            Text(v, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        }
    }
}

/** 次要说明文字（bodySmall + onSurfaceVariant）。 */
@Composable
fun CaptionText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}

/** 状态页统一骨架：固定高度并居中，供加载/错误/空态复用。 */
@Composable
private fun StateColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        content = content
    )
}

@Composable
fun LoadingView(text: String) = StateColumn {
    CircularProgressIndicator()
    Spacer(Modifier.height(12.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun ErrorView(text: String, onRetry: () -> Unit) = StateColumn {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onRetry) { Text("重试") }
}

@Composable
fun EmptyView(text: String) = StateColumn {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
