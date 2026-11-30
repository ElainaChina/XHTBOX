package io.github.sadami3066.sora.ui.common.chat

import java.net.URI

internal data class BrowserCommentItem(
    val selector: String,
    val snippet: String,
    val comment: String,
)

internal sealed interface StructuredUserBlock {
    data class BrowserComments(
        val pageTitle: String,
        val pageUrl: String,
        val pageHost: String,
        val items: List<BrowserCommentItem>,
    ) : StructuredUserBlock

    data class GoalRound(
        val round: Int?,
        val maxRounds: Int?,
        val objective: String,
        val note: String?,
    ) : StructuredUserBlock

    data class Reminder(
        val title: String?,
        val body: String,
    ) : StructuredUserBlock

    data class JobWakeup(
        val label: String,
        val status: String?,
        val summary: String?,
    ) : StructuredUserBlock
}

internal data class ParsedStructuredUserContent(
    val blocks: List<StructuredUserBlock>,
    val plainText: String,
)

private const val XML_ATTRS_PATTERN = """(?:[^>"']|"[^"]*"|'[^']*')*"""

private val BROWSER_COMMENTS_XML_REGEX = Regex(
    """<browser_comments\b($XML_ATTRS_PATTERN)>([\s\S]*?)</browser_comments>""",
    RegexOption.IGNORE_CASE,
)
private val BROWSER_ITEM_XML_REGEX = Regex(
    """<item\b($XML_ATTRS_PATTERN)>([\s\S]*?)</item>""",
    RegexOption.IGNORE_CASE,
)
private val XML_ATTR_REGEX = Regex("""(\w+)\s*=\s*"([^"]*)"""")
private val GOAL_ROUND_XML_REGEX = Regex(
    """<goal_round\b($XML_ATTRS_PATTERN)>([\s\S]*?)</goal_round>""",
    RegexOption.IGNORE_CASE,
)
private val REMINDER_PREFIX_REGEX = Regex(
    """^\[(Reminder|定时提醒)(?:\s*[:：]\s*([^\]]+))?]\s*([\s\S]+)$""",
    RegexOption.IGNORE_CASE,
)
private val JOB_WAKEUP_REGEX = Regex(
    """^\[(?:Background\s+(?:task|job)|后台任务)\s*([^\]]*)]\s*([\s\S]*)$""",
    RegexOption.IGNORE_CASE,
)
private val JOB_FINISHED_LINE_REGEX = Regex(
    """^background\s+job\s+(\S+)\s+\((.+?)\)\s+finished\s+\[status:\s*([^\]]+)\];?(?:\s*([\s\S]*))?$""",
    RegexOption.IGNORE_CASE,
)
private val GOAL_OBJECTIVE_LINE_REGEX = Regex("""^Objective:\s*(.+)$""", RegexOption.IGNORE_CASE)
private val GOAL_ROUND_LINE_REGEX = Regex("""^Round:\s*(\d+)(?:\s*/\s*(\d+))?""", RegexOption.IGNORE_CASE)
private val LEGACY_PAGE_COMMENTS_REGEX = Regex(
    """^Comments on page:\s*(https?://\S+)(?:\s*\(([^)]+)\))?\s*\n([\s\S]+)$""",
    RegexOption.IGNORE_CASE,
)

private fun parseAttrs(raw: String): Map<String, String> = buildMap {
    XML_ATTR_REGEX.findAll(raw).forEach { match ->
        put(match.groupValues[1].lowercase(), match.groupValues[2].trim())
    }
}

private fun extractHost(url: String): String {
    if (url.isBlank()) return ""
    return runCatching { URI(url).host?.removePrefix("www.").orEmpty() }.getOrDefault("")
}

internal fun parseStructuredUserContent(raw: String): ParsedStructuredUserContent {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ParsedStructuredUserContent(emptyList(), "")

    val blocks = mutableListOf<StructuredUserBlock>()
    var remaining = trimmed

    // 1. <browser_comments ...>...</browser_comments>
    remaining = BROWSER_COMMENTS_XML_REGEX.replace(remaining) { match ->
        val attrs = parseAttrs(match.groupValues[1])
        val inner = match.groupValues[2]
        val items = BROWSER_ITEM_XML_REGEX.findAll(inner).map { itemMatch ->
            val itemAttrs = parseAttrs(itemMatch.groupValues[1])
            BrowserCommentItem(
                selector = itemAttrs["selector"].orEmpty(),
                snippet = itemAttrs["snippet"].orEmpty(),
                comment = itemMatch.groupValues[2].trim(),
            )
        }.toList()
        val url = attrs["url"].orEmpty()
        val title = attrs["title"].orEmpty().ifBlank { extractHost(url) }
        blocks += StructuredUserBlock.BrowserComments(
            pageTitle = title,
            pageUrl = url,
            pageHost = extractHost(url),
            items = items,
        )
        ""
    }.trim()

    // 2. <goal_round ...>...</goal_round>
    remaining = GOAL_ROUND_XML_REGEX.replace(remaining) { match ->
        val attrs = parseAttrs(match.groupValues[1])
        val inner = match.groupValues[2].trim()
        val lines = inner.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var parsedObjective = attrs["objective"].orEmpty()
        var parsedRound = attrs["round"]?.toIntOrNull()
        var parsedMax = attrs["max"]?.toIntOrNull() ?: attrs["maxrounds"]?.toIntOrNull()
        val noteLines = mutableListOf<String>()
        for (line in lines) {
            val objMatch = GOAL_OBJECTIVE_LINE_REGEX.matchEntire(line)
            if (objMatch != null && parsedObjective.isBlank()) {
                parsedObjective = objMatch.groupValues[1].trim()
                continue
            }
            val roundMatch = GOAL_ROUND_LINE_REGEX.matchEntire(line)
            if (roundMatch != null && parsedRound == null) {
                parsedRound = roundMatch.groupValues[1].toIntOrNull()
                parsedMax = roundMatch.groupValues[2].toIntOrNull() ?: parsedMax
                continue
            }
            noteLines += line
        }
        val objective = parsedObjective.ifBlank { noteLines.firstOrNull().orEmpty() }
        val note = (if (parsedObjective.isBlank() && noteLines.isNotEmpty()) noteLines.drop(1) else noteLines)
            .joinToString("\n")
            .takeIf { it.isNotBlank() }
        blocks += StructuredUserBlock.GoalRound(
            round = parsedRound,
            maxRounds = parsedMax,
            objective = objective,
            note = note,
        )
        ""
    }.trim()

    // 3. Legacy "Comments on page: ..."
    if (blocks.isEmpty()) {
        val legacy = LEGACY_PAGE_COMMENTS_REGEX.matchEntire(remaining)
        if (legacy != null) {
            val url = legacy.groupValues[1].trim()
            val title = legacy.groupValues[2].trim().ifBlank { extractHost(url) }
            val body = legacy.groupValues[3].trim()
            val items = body.lines()
                .map { it.trim() }
                .filter { it.startsWith("Comment:", ignoreCase = true) || it.startsWith("- ") }
                .map { line ->
                    BrowserCommentItem(
                        selector = "",
                        snippet = "",
                        comment = line.removePrefix("Comment:").removePrefix("comment:").removePrefix("- ").trim().trim('"'),
                    )
                }
                .ifEmpty { listOf(BrowserCommentItem("", "", body.take(180))) }
            blocks += StructuredUserBlock.BrowserComments(
                pageTitle = title,
                pageUrl = url,
                pageHost = extractHost(url),
                items = items,
            )
            remaining = ""
        }
    }

    // 4. [Reminder] / [定时提醒]
    if (blocks.isEmpty()) {
        val rem = REMINDER_PREFIX_REGEX.matchEntire(remaining)
        if (rem != null) {
            blocks += StructuredUserBlock.Reminder(
                title = rem.groupValues[2].trim().takeIf { it.isNotEmpty() },
                body = rem.groupValues[3].trim(),
            )
            remaining = ""
        }
    }

    // 5. background job <id> (<label>) finished [status: ...] or [Background task ...] / [后台任务 ...]
    if (blocks.isEmpty()) {
        val finished = JOB_FINISHED_LINE_REGEX.matchEntire(remaining)
        if (finished != null) {
            val label = finished.groupValues[2].trim().ifBlank { finished.groupValues[1].trim() }
            val status = finished.groupValues[3].trim().takeIf { it.isNotEmpty() }
            blocks += StructuredUserBlock.JobWakeup(
                label = label,
                status = status,
                summary = null,
            )
            remaining = ""
        } else {
            val job = JOB_WAKEUP_REGEX.matchEntire(remaining)
            if (job != null) {
                val header = job.groupValues[1].trim()
                val detail = job.groupValues[2].trim().takeIf { it.isNotEmpty() }
                blocks += StructuredUserBlock.JobWakeup(
                    label = header.ifBlank { detail?.lineSequence()?.firstOrNull().orEmpty() },
                    status = null,
                    summary = detail,
                )
                remaining = ""
            }
        }
    }

    return ParsedStructuredUserContent(blocks = blocks, plainText = remaining)
}
