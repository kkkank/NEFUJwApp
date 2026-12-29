package com.lindajw.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.lindajw.app.model.TermOption

/** 分组标题：左侧短色条强调层级，供所有页面复用。 */
@Composable
fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(horizontal = 2.dp)
    ) {
        Box(
            Modifier.size(width = 3.dp, height = 14.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** 统一圆角面板：所有列表、卡片与状态区共用同一底色与圆角。 */
@Composable
fun PanelSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(content = content)
    }
}

/** 面板内缩分隔线，与左侧图标块对齐。 */
@Composable
fun PanelDivider(startPadding: Dp = 66.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startPadding),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    )
}

/** 统一面板条目：浅色圆角图标块 + 标题/说明 + 右侧箭头或自定义配件。 */
@Composable
fun PanelRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconContainer: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
        } else if (icon != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = iconContainer
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.padding(9.dp).size(22.dp)
                )
            }
        }
        Column(
            Modifier
                .weight(1f)
                .then(if (icon != null || leading != null) Modifier.padding(start = 14.dp) else Modifier)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurface,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        } else if (showChevron) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** 下拉筛选 Chip：显示当前选中项，点击弹出选项菜单，可加类型前缀。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionChip(
    fallbackLabel: String,
    options: List<TermOption>?,
    current: String,
    onSelect: (String) -> Unit,
    labelPrefix: String? = null
) {
    var open by remember { mutableStateOf(false) }
    val label = options?.firstOrNull { it.value == current }?.label
        ?: current.ifBlank { fallbackLabel }
    val chipText = if (labelPrefix.isNullOrBlank()) label else "$labelPrefix：$label"
    val enabled = !options.isNullOrEmpty()
    Box {
        FilterChip(
            selected = false,
            enabled = enabled,
            onClick = { open = true },
            label = { Text(chipText, maxLines = 1) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f),
                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            ),
            border = FilterChipDefaults.filterChipBorder(
                enabled = enabled,
                selected = false,
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                disabledBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
            )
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
            .padding(horizontal = 16.dp, vertical = 4.dp),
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
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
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

/** 统一原生页顶栏：加粗标题、表面底色、返回与刷新。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubPageTopBar(
    title: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    loading: Boolean,
    hasData: Boolean,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column {
        TopAppBar(
            modifier = Modifier.zIndex(1f),
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            title = {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            actions = {
                actions()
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
    PanelSurface(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
}

/** 登录过期提示条，点击重新登录并刷新当前页面。 */
@Composable
fun LoginExpiredHint(onClick: () -> Unit) {
    PanelSurface(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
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
        PanelSurface(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Text(
                error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
    CacheStatusBanner(fromCache = fromCache, loading = loading, cachedHint = cachedHint)
    if (loginExpired) LoginExpiredHint(onClick = onRelogin)
}

/** 统计卡：短色条标签 + 主题色主值 + 可选排名，底色与面板保持一致。 */
@Composable
fun StatCard(
    label: String,
    value: String,
    rank: String = "",
    index: Int = 0,
    modifier: Modifier = Modifier
) {
    PanelSurface(modifier = modifier.clip(RoundedCornerShape(16.dp))) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(width = 3.dp, height = 12.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (rank.isNotBlank()) {
                Text(rank, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** 课程条目卡片：突出课程名与浅绿主值标签，其余字段按表头顺序展示。 */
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
    shape: Shape = RoundedCornerShape(16.dp),
    colors: CardColors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
) {
    val nameIdx = headers.indexOf(nameHeader)
    val highlightIdx = headers.indexOf(highlightHeader)
    val name = row.getOrNull(nameIdx).orEmpty()
    val highlight = row.getOrNull(highlightIdx).orEmpty()
    val emphasisStyle = highlightStyle ?: MaterialTheme.typography.labelMedium
    val body: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(width = 3.dp, height = 18.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    name.ifBlank { "未命名课程" },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (highlight.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            highlightFormat(highlight),
                            style = emphasisStyle,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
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

/** 状态页统一骨架：圆角面板内固定高度并居中，供加载/错误/空态复用。 */
@Composable
private fun StateColumn(content: @Composable ColumnScope.() -> Unit) {
    PanelSurface(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = content
        )
    }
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
