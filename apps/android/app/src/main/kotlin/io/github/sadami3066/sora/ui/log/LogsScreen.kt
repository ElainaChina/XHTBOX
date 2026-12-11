package io.github.sadami3066.sora.ui.log

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.sadami3066.sora.R
import io.github.sadami3066.sora.data.log.AppLog
import io.github.sadami3066.sora.data.log.LogCatalog
import io.github.sadami3066.sora.data.log.LogEvent
import io.github.sadami3066.sora.data.log.Telemetry
import io.github.sadami3066.sora.design.DdChip
import io.github.sadami3066.sora.design.DdDialog
import io.github.sadami3066.sora.design.DdEmptyState
import io.github.sadami3066.sora.design.DdGroupCard
import io.github.sadami3066.sora.design.DdIconButton
import io.github.sadami3066.sora.design.DdIcons
import io.github.sadami3066.sora.design.DdListRow
import io.github.sadami3066.sora.design.DdPageScaffold
import io.github.sadami3066.sora.design.DdPressable
import io.github.sadami3066.sora.design.DdRowDivider
import io.github.sadami3066.sora.design.DdSearchField
import io.github.sadami3066.sora.design.DdSectionLabel
import io.github.sadami3066.sora.design.DdShapes
import io.github.sadami3066.sora.design.DdSpacing
import io.github.sadami3066.sora.design.DdTextAction
import io.github.sadami3066.sora.design.DdType
import io.github.sadami3066.sora.design.soraColors
import io.github.sadami3066.sora.ui.common.shareChooser
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REFRESH_INTERVAL_MS = 2_000L

/** 运行日志查看页：内存环列表 + 级别/关键字筛选 + 详情复制 + 运维日志包导出。 */
@Composable
fun LogsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = soraColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var events by remember { mutableStateOf(AppLog.snapshot()) }
    var levelFilter by remember { mutableStateOf<LogEvent.Level?>(null) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<LogEvent?>(null) }
    var exporting by remember { mutableStateOf(false) }

    // 活页数据：页面停留期间每 2 秒刷新一次内存环快照
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(REFRESH_INTERVAL_MS)
            events = AppLog.snapshot()
        }
    }

    val visible = remember(events, levelFilter, query) {
        val keyword = query.trim().lowercase()
        events.filter { event ->
            (levelFilter == null || event.level == levelFilter) &&
                (keyword.isEmpty() || matches(event, keyword))
        }
    }

    DdPageScaffold(
        topBar = {
            DdIconButton(
                icon = DdIcons.ArrowLeft,
                onClick = onBack,
                contentDescription = stringResource(R.string.settings_back),
                tint = colors.ink,
                iconSize = 21.dp,
            )
        },
        modifier = modifier,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = DdSpacing.ScreenHorizontal),
        ) {
            Text(
                text = stringResource(R.string.log_title),
                style = DdType.pageTitle,
                color = colors.ink,
            )
            Spacer(Modifier.height(DdSpacing.Xs))
            Text(
                text = stringResource(R.string.log_count_format, visible.size, events.size),
                style = DdType.bodySmall,
                color = colors.inkTertiary,
            )
            Spacer(Modifier.height(DdSpacing.Md))

            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(DdSpacing.Xs),
            ) {
                DdChip(
                    text = stringResource(R.string.log_filter_all),
                    onClick = { levelFilter = null },
                    selected = levelFilter == null,
                )
                for (level in listOf(
                    LogEvent.Level.FATAL,
                    LogEvent.Level.ERROR,
                    LogEvent.Level.WARN,
                    LogEvent.Level.INFO,
                    LogEvent.Level.DEBUG,
                )) {
                    DdChip(
                        text = levelLabel(level),
                        onClick = { levelFilter = level },
                        selected = levelFilter == level,
                    )
                }
            }
            Spacer(Modifier.height(DdSpacing.Sm))
            DdSearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.log_search_hint),
                clearContentDescription = stringResource(R.string.log_close),
            )

            Spacer(Modifier.height(DdSpacing.Card))
            DdSectionLabel(
                stringResource(R.string.log_export),
                Modifier.padding(start = DdSpacing.Xs),
            )
            Spacer(Modifier.height(6.dp))
            DdGroupCard {
                DdListRow(
                    icon = DdIcons.Share,
                    title = stringResource(R.string.log_export),
                    subtitle = stringResource(R.string.log_export_hint),
                    onClick = {
                        if (exporting) return@DdListRow
                        exporting = true
                        scope.launch {
                            val done = withContext(Dispatchers.IO) { exportLogBundle(context) }
                            exporting = false
                            Telemetry.track(
                                Telemetry.Event.LOG_EXPORT,
                                mapOf("结果" to if (done) "成功" else "空包"),
                            )
                            Toast.makeText(
                                context,
                                if (done) R.string.log_export_done else R.string.log_export_empty,
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    modifier = Modifier.testTag("logs_export"),
                )
            }

            Spacer(Modifier.height(DdSpacing.Card))
            DdSectionLabel(
                stringResource(R.string.log_title),
                Modifier.padding(start = DdSpacing.Xs),
            )
            Spacer(Modifier.height(6.dp))
            if (visible.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    DdEmptyState(text = stringResource(R.string.log_empty))
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(visible, key = { it.timestampMs.toString() + it.code + it.message.hashCode() }) { event ->
                        LogRow(event = event, onClick = { selected = event })
                    }
                    item { Spacer(Modifier.height(DdSpacing.Huge)) }
                }
            }
        }
    }

    selected?.let { event ->
        LogDetailDialog(event = event, onDismiss = { selected = null })
    }
}

private fun matches(event: LogEvent, keyword: String): Boolean =
    event.code.lowercase().contains(keyword) ||
        event.message.lowercase().contains(keyword) ||
        LogCatalog.lookup(event.code).title.contains(keyword) ||
        event.args.any { it.key.lowercase().contains(keyword) || it.value.lowercase().contains(keyword) } ||
        event.stack?.lowercase()?.contains(keyword) == true

@Composable
private fun levelLabel(level: LogEvent.Level): String = when (level) {
    LogEvent.Level.FATAL -> stringResource(R.string.log_level_fatal)
    LogEvent.Level.ERROR -> stringResource(R.string.log_level_error)
    LogEvent.Level.WARN -> stringResource(R.string.log_level_warn)
    LogEvent.Level.INFO -> stringResource(R.string.log_level_info)
    LogEvent.Level.DEBUG -> stringResource(R.string.log_level_debug)
}

@Composable
private fun moduleLabel(module: LogEvent.Module): String = when (module) {
    LogEvent.Module.ENG -> "引擎"
    LogEvent.Module.PVD -> "服务商"
    LogEvent.Module.NET -> "网络"
    LogEvent.Module.PLG -> "插件"
    LogEvent.Module.STO -> "存储"
    LogEvent.Module.UPD -> "更新"
    LogEvent.Module.MKT -> "市场"
    LogEvent.Module.UI -> "界面"
    LogEvent.Module.SYS -> "系统"
    LogEvent.Module.BOT -> "人格包"
}

private fun levelColor(
    level: LogEvent.Level,
    colors: io.github.sadami3066.sora.design.SoraColors,
): androidx.compose.ui.graphics.Color = when (level) {
    LogEvent.Level.FATAL, LogEvent.Level.ERROR -> colors.danger
    LogEvent.Level.WARN -> colors.warning
    LogEvent.Level.INFO -> colors.accent
    LogEvent.Level.DEBUG -> colors.inkTertiary
}

@Composable
private fun LogRow(event: LogEvent, onClick: () -> Unit) {
    val colors = soraColors()
    val catalog = LogCatalog.lookup(event.code)
    DdPressable(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = DdShapes.Row,
        contentDescription = catalog.title,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = DdSpacing.Md, vertical = DdSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(levelColor(event.level, colors), CircleShape),
            )
            Spacer(Modifier.width(DdSpacing.Md))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = event.code,
                        style = DdType.bodySmall,
                        color = colors.ink,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = catalog.title,
                        style = DdType.bodySmall,
                        color = colors.inkSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = event.message,
                    style = DdType.bodySmall,
                    color = colors.inkTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = formatRowTime(event.timestampMs),
                    style = DdType.micro,
                    color = colors.inkTertiary,
                )
            }
        }
    }
}

@Composable
private fun LogDetailDialog(event: LogEvent, onDismiss: () -> Unit) {
    val colors = soraColors()
    val context = LocalContext.current
    val catalog = LogCatalog.lookup(event.code)
    DdDialog(
        onDismissRequest = onDismiss,
        title = catalog.title,
        content = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                DetailLine(stringResource(R.string.log_detail_time), formatFullTime(event.timestampMs))
                DetailLine(stringResource(R.string.log_detail_level), levelLabel(event.level))
                DetailLine(stringResource(R.string.log_detail_module), moduleLabel(event.module))
                DetailLine(stringResource(R.string.log_detail_code), event.code)
                DetailLine(stringResource(R.string.log_detail_cause), catalog.cause)
                DetailLine(stringResource(R.string.log_detail_action), catalog.action)
                DetailLine(stringResource(R.string.log_detail_message), event.message)
                if (event.args.isNotEmpty()) {
                    DetailLine(
                        stringResource(R.string.log_detail_args),
                        event.args.entries.joinToString("\n") { "${it.key}：${it.value}" },
                    )
                }
                event.traceId?.let { DetailLine(stringResource(R.string.log_detail_trace), it) }
                event.sourceTag?.let { DetailLine(stringResource(R.string.log_detail_tag), it) }
                event.stack?.let { DetailLine(stringResource(R.string.log_detail_stack), it) }
            }
        },
        actions = {
            DdTextAction(
                text = stringResource(R.string.log_copy),
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("log", detailText(event)))
                    Toast.makeText(context, R.string.log_copied, Toast.LENGTH_SHORT).show()
                },
                color = colors.accent,
            )
            Spacer(Modifier.weight(1f))
            DdTextAction(
                text = stringResource(R.string.log_close),
                onClick = onDismiss,
                color = colors.inkSecondary,
            )
        },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    val colors = soraColors()
    Text(text = label, style = DdType.bodySmall, color = colors.inkTertiary)
    Spacer(Modifier.height(DdSpacing.Xxs))
    Text(
        text = value,
        style = DdType.bodySmall,
        color = colors.ink,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
}

private fun detailText(event: LogEvent): String = buildString {
    val catalog = LogCatalog.lookup(event.code)
    append("时间：").append(formatFullTime(event.timestampMs)).append('\n')
    append("级别：").append(event.level.name).append('\n')
    append("模块：").append(event.module.name).append('\n')
    append("错误码：").append(event.code).append('\n')
    append("事件：").append(catalog.title).append('\n')
    append("可能原因：").append(catalog.cause).append('\n')
    append("建议动作：").append(catalog.action).append('\n')
    append("技术原文：").append(event.message).append('\n')
    if (event.args.isNotEmpty()) {
        append("附加参数：")
        event.args.forEach { (k, v) -> append("\n").append(k).append("：").append(v) }
        append('\n')
    }
    event.traceId?.let { append("追踪 ID：").append(it).append('\n') }
    event.sourceTag?.let { append("来源标记：").append(it).append('\n') }
    event.stack?.let { append("堆栈：").append(it).append('\n') }
}

private fun exportLogBundle(context: Context): Boolean {
    val export = File(context.cacheDir, "export").apply { mkdirs() }
    val zip = File(export, "sora-logs-${BundleTimestamp.format(Date())}.zip")
    if (zip.isFile && !zip.delete()) {
        AppLog.warn(LogEvent.Module.SYS, "XHT-SYS-0504", "旧日志包文件删除失败，导出中止")
        return false
    }
    if (!AppLog.exportBundle(zip)) return false
    val shared = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", zip)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(shareChooser(context, intent, context.getString(R.string.log_export)))
    }.onFailure { error ->
        AppLog.error(
            LogEvent.Module.SYS,
            "XHT-SYS-0502",
            "日志包分享失败",
            mapOf(
                "包" to zip.name,
                "大小" to "${zip.length()} bytes",
                "异常" to "${error.javaClass.simpleName}: ${error.message}",
            ),
            throwable = error,
        )
    }.isSuccess
    if (!shared) zip.delete()
    return shared
}

private val RowTimeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
private val RowDayFormat = SimpleDateFormat("M月d日 HH:mm:ss", Locale.getDefault())
private val FullTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())
private val BundleTimestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)

@Composable
private fun formatRowTime(timestampMs: Long): String {
    val today = remember { java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_YEAR) }
    return remember(timestampMs, today) {
        val calendar = java.util.Calendar.getInstance().apply { timeInMillis = timestampMs }
        if (calendar.get(java.util.Calendar.DAY_OF_YEAR) == today) {
            RowTimeFormat.format(Date(timestampMs))
        } else {
            RowDayFormat.format(Date(timestampMs))
        }
    }
}

private fun formatFullTime(timestampMs: Long): String =
    FullTimeFormat.format(Date(timestampMs))
