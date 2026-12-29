package com.lindajw.app.ui.notice

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Html
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lindajw.app.AppViewModel
import com.lindajw.app.model.NoticeAttachment
import com.lindajw.app.model.NoticeDetail
import com.lindajw.app.model.NoticeItem
import com.lindajw.app.ui.common.CaptionText
import com.lindajw.app.ui.common.EmptyView
import com.lindajw.app.ui.common.ErrorView
import com.lindajw.app.ui.common.LoadingView
import com.lindajw.app.ui.common.PanelDivider
import com.lindajw.app.ui.common.PanelRow
import com.lindajw.app.ui.common.PanelSurface
import com.lindajw.app.ui.common.SectionTitle
import com.lindajw.app.ui.common.SubPageTopBar

/** 通知公告页：首页通知列表与公告详情，按需实时读取，不持久化缓存。 */
@Composable
fun NoticeScreen(vm: AppViewModel, onClose: () -> Unit) {
    var selectedId by remember { mutableStateOf<String?>(null) }

    BackHandler {
        if (selectedId != null) {
            selectedId = null
            vm.cancelNoticeDetail()
        } else {
            onClose()
        }
    }
    DisposableEffect(Unit) {
        onDispose { vm.cancelNoticeDetail() }
    }

    // 复用主页已加载的通知列表，为空时按需拉取
    LaunchedEffect(Unit) {
        if (vm.noticeItems.isEmpty() && !vm.noticeLoading) {
            vm.requireLoginThen { vm.loadNotices() }
        }
    }

    val id = selectedId
    if (id != null) {
        NoticeDetailView(
            vm = vm,
            id = id,
            onBack = {
                selectedId = null
                vm.cancelNoticeDetail()
            }
        )
    } else {
        NoticeListView(vm = vm, onClose = onClose, onOpen = { item ->
            selectedId = item.id
            vm.loadNoticeDetail(item.id)
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoticeListView(
    vm: AppViewModel,
    onClose: () -> Unit,
    onOpen: (NoticeItem) -> Unit
) {
    val items = vm.noticeItems
    val loading = vm.noticeLoading
    val error = vm.noticeError

    fun reload() {
        if (vm.noticeLoginExpired) vm.requireLoginAfterSessionLoss { vm.loadNotices() }
        else vm.requireLoginThen { vm.loadNotices() }
    }

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar(
            title = "通知公告",
            onBack = onClose,
            onRefresh = { reload() },
            loading = loading,
            hasData = items.isNotEmpty()
        )
        when {
            items.isEmpty() && loading -> LoadingView("正在加载通知…")
            items.isEmpty() && error != null -> ErrorView(error) { reload() }
            items.isEmpty() -> EmptyView("暂无通知公告")
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                item {
                    PanelSurface {
                        items.forEachIndexed { index, item ->
                            if (index > 0) PanelDivider()
                            NoticeListItem(item, onClick = { onOpen(item) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeListItem(item: NoticeItem, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    PanelRow(
        title = item.title.ifBlank { "未命名通知" },
        subtitle = item.subtitle.ifBlank { null },
        showChevron = true,
        onClick = onClick,
        leading = {
            if (item.badge.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.primaryContainer
                ) {
                    Text(
                        item.badge,
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp)
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = scheme.primaryContainer
                ) {
                    androidx.compose.material3.Icon(
                        Icons.Filled.Notifications,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.padding(9.dp).size(22.dp)
                    )
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoticeDetailView(
    vm: AppViewModel,
    id: String,
    onBack: () -> Unit
) {
    val detail = vm.noticeDetail
    val loading = vm.noticeDetailLoading
    val error = vm.noticeDetailError
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        SubPageTopBar(
            title = "公告详情",
            onBack = onBack,
            onRefresh = { vm.loadNoticeDetail(id) },
            loading = loading,
            hasData = detail != null
        )
        when {
            detail == null && loading -> LoadingView("正在加载公告…")
            detail == null && error != null -> ErrorView(error) { vm.loadNoticeDetail(id) }
            detail == null -> EmptyView("暂无公告内容")
            else -> NoticeDetailContent(
                detail = detail,
                onDownload = { attachment ->
                    vm.downloadNoticeAttachment(attachment)
                    Toast.makeText(context.applicationContext, "已开始下载附件", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}

@Composable
private fun NoticeDetailContent(
    detail: NoticeDetail,
    onDownload: (NoticeAttachment) -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionTitle("公告信息")
        PanelSurface(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    detail.title.ifBlank { "公告详情" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (detail.meta.isNotEmpty()) {
                    PanelDivider(startPadding = 0.dp)
                    Spacer(Modifier.height(8.dp))
                    detail.meta.forEachIndexed { index, (label, value) ->
                        if (label.isBlank() && value.isBlank()) return@forEachIndexed
                        if (index > 0) Spacer(Modifier.height(4.dp))
                        Row(Modifier.padding(vertical = 2.dp)) {
                            if (label.isNotBlank()) {
                                CaptionText("${label.trimEnd('：', ':')}：", Modifier.width(88.dp))
                            }
                            Text(value, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        SectionTitle("正文")
        PanelSurface(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                if (detail.contentHtml.isNotBlank()) {
                    NoticeHtmlContent(detail.contentHtml)
                } else {
                    CaptionText("暂无正文内容")
                }
            }
        }
        if (detail.attachments.isNotEmpty()) {
            SectionTitle("附件")
            PanelSurface(Modifier.fillMaxWidth()) {
                detail.attachments.forEachIndexed { index, attachment ->
                    if (index > 0) PanelDivider()
                    PanelRow(
                        title = attachment.label,
                        subtitle = "点击下载附件",
                        icon = Icons.Filled.Info,
                        showChevron = true,
                        onClick = { onDownload(attachment) }
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** 渲染公告正文 HTML，不加载正文中的远程图片。 */
@Composable
private fun NoticeHtmlContent(html: String) {
    val dark = isSystemInDarkTheme()
    val textColor = if (dark) Color.rgb(0xE6, 0xE6, 0xE6) else Color.rgb(0x22, 0x22, 0x22)
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { ctx -> TextView(ctx) },
        update = { tv ->
            tv.textSize = 15f
            tv.setTextColor(textColor)
            tv.text = Html.fromHtml(
                html,
                Html.FROM_HTML_MODE_COMPACT,
                Html.ImageGetter { _ ->
                    ColorDrawable(Color.TRANSPARENT).apply { setBounds(0, 0, 0, 0) }
                },
                null
            )
        }
    )
}
