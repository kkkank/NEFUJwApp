package com.lindajw.app.data

import java.util.concurrent.ConcurrentHashMap

/**
 * 油猴 URL 规则匹配。
 *
 * @match 使用 <scheme>://<host><path> 三段式；@include/@exclude 使用整 URL glob
 * 或 /正则/flags 字面量。@exclude 优先；无任何规则时默认全匹配。
 */
object UrlPatternMatcher {
    private val cache = ConcurrentHashMap<String, Pair<Regex?, String?>>()

    /** 页面 URL 是否命中脚本规则。 */
    fun matches(url: String, script: UserScript): Boolean {
        if (script.excludes.any { matches(url, it, allowRegex = true) }) return false
        val noFragment = url.substringBefore('#')
        val candidates = script.matches.map { Triple(noFragment, it, false) } +
            script.includes.map { Triple(url, it, true) }
        if (candidates.isEmpty()) return true
        return candidates.any { (target, pattern, allowRegex) -> matches(target, pattern, allowRegex) }
    }

    /** 列出无效规则，供脚本管理界面提示。 */
    fun warnings(script: UserScript): List<String> = buildList {
        script.matches.forEach { p -> error(p, false)?.let { add("@match $p：$it") } }
        script.includes.forEach { p -> error(p, true)?.let { add("@include $p：$it") } }
        script.excludes.forEach { p -> error(p, true)?.let { add("@exclude $p：$it") } }
    }

    private fun matches(url: String, pattern: String, allowRegex: Boolean): Boolean {
        val (regex, _) = compile(pattern, allowRegex)
        return regex?.find(url) != null
    }

    private fun error(pattern: String, allowRegex: Boolean): String? {
        val (_, error) = compile(pattern, allowRegex)
        return error
    }

    private fun compile(pattern: String, allowRegex: Boolean): Pair<Regex?, String?> {
        val key = if (allowRegex) "r|$pattern" else "m|$pattern"
        cache[key]?.let { return it }
        val result = build(pattern, allowRegex)
        cache[key] = result
        return result
    }

    private fun build(pattern: String, allowRegex: Boolean): Pair<Regex?, String?> {
        val raw = pattern.trim()
        if (raw.isEmpty()) return null to "规则为空"
        if (allowRegex && raw.startsWith("/")) {
            parseRegexLiteral(raw)?.let { return it to null }
        }
        if (!allowRegex && raw.startsWith("/") && raw.lastIndexOf('/') > 0) {
            return null to "@match 不支持正则字面量"
        }
        return if (allowRegex) buildUrlGlob(raw) else buildMatchPattern(raw)
    }

    /** 解析 /pattern/flags；flags 支持 i、m、s。 */
    private fun parseRegexLiteral(raw: String): Regex? {
        val lastSlash = raw.lastIndexOf('/')
        if (lastSlash <= 0) return null
        val body = raw.substring(1, lastSlash)
        val flags = raw.substring(lastSlash + 1)
        val options = mutableSetOf<RegexOption>()
        if ('i' in flags) options += RegexOption.IGNORE_CASE
        if ('m' in flags) options += RegexOption.MULTILINE
        if ('s' in flags) options += RegexOption.DOT_MATCHES_ALL
        return runCatching { Regex(body, options) }.getOrNull()
    }

    /** include/exclude 的整 URL glob：* 任意字符，? 单字符，大小写不敏感。 */
    private fun buildUrlGlob(raw: String): Pair<Regex?, String?> {
        val schemeEnd = raw.indexOf("://")
        val sb = StringBuilder("(?i)^")
        for (i in raw.indices) {
            when (raw[i]) {
                '*' -> when {
                    schemeEnd > 0 && i < schemeEnd -> sb.append("[^:]*")
                    schemeEnd >= 0 && i == schemeEnd + 3 -> sb.append("[^/]*")
                    else -> sb.append(".*")
                }
                '?' -> sb.append('.')
                else -> sb.append(Regex.escape(raw[i].toString()))
            }
        }
        sb.append('$')
        return runCatching { Regex(sb.toString()) }.getOrNull() to null
    }

    /** @match 三段式规则；fragment 不参与匹配，path 中的 ? 是查询分隔符而非通配符。 */
    private fun buildMatchPattern(raw: String): Pair<Regex?, String?> {
        val sep = raw.indexOf("://")
        val schemePart: String
        val rest: String
        if (sep >= 0) {
            schemePart = raw.substring(0, sep)
            rest = raw.substring(sep + 3)
        } else {
            if (raw.startsWith("//") || raw.startsWith("*//") || raw.startsWith(":")) {
                return null to "缺少有效协议"
            }
            schemePart = "*"
            rest = raw
        }
        val schemes = expandScheme(schemePart)
            ?: return null to "不支持的协议：$schemePart"

        val slash = rest.indexOf('/')
        val hostPart: String
        val pathPart: String
        if (slash >= 0) {
            hostPart = rest.substring(0, slash)
            pathPart = rest.substring(slash)
        } else {
            hostPart = rest
            // 无 path 按根页面处理，不写成 /*，否则会误命中其他路径
            pathPart = "/"
        }
        val (host, port) = splitHostPort(hostPart)
            ?: return null to "主机名无效：$hostPart"
        val hostRegex = buildHostRegex(host)
            ?: return null to "主机名通配符无效：$host"
        val portRegex = when (port) {
            null, "", "*" -> "(?::\\d+)?"
            else -> ":$port"
        }
        val pathRegex = pathGlobToRegex(pathPart)
        val schemeRegex = schemes.joinToString("|") { Regex.escape(it) }
        val pattern = "^(?i:(?:$schemeRegex)://$hostRegex$portRegex)$pathRegex$"
        return runCatching { Regex(pattern) }.getOrNull() to null
    }

    private fun expandScheme(scheme: String): List<String>? {
        val value = scheme.trim()
        if (value == "*") return listOf("http", "https")
        if (value in setOf("http", "https", "ftp", "file")) return listOf(value)
        if ('*' !in value) return null
        val supported = listOf("http", "https", "ftp", "file")
        val sb = StringBuilder("(?i)^")
        value.forEach { c ->
            when (c) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                else -> sb.append(Regex.escape(c.toString()))
            }
        }
        sb.append('$')
        val regex = runCatching { Regex(sb.toString()) }.getOrNull() ?: return null
        return supported.filter { regex.matches(it) }.takeIf { it.isNotEmpty() }
    }

    private fun splitHostPort(hostPart: String): Pair<String, String?>? {
        if (hostPart.isEmpty()) return "" to null
        if (hostPart.startsWith("[")) {
            val close = hostPart.indexOf(']')
            if (close < 0) return null
            val tail = hostPart.substring(close + 1)
            val port = if (tail.startsWith(":")) tail.substring(1) else null
            if (port != null && port.any { !it.isDigit() && it != '*' }) return null
            return hostPart.substring(0, close + 1) to port
        }
        val idx = hostPart.lastIndexOf(':')
        if (idx >= 0) {
            val host = hostPart.substring(0, idx)
            val port = hostPart.substring(idx + 1)
            if (host.isEmpty() || port.any { !it.isDigit() && it != '*' }) return null
            return host to port
        }
        return hostPart to null
    }

    private fun buildHostRegex(host: String): String? {
        if (host.isEmpty()) return ""
        if (host == "*") return "[^/]*"
        if (host.startsWith("*.")) return "(?:[^.]+\\.)?${Regex.escape(host.substring(2))}"
        if (host.startsWith("*")) return "(?:[^.]+\\.)?${Regex.escape(host.substring(1))}"
        if (host.any { !it.isLetterOrDigit() && it !in ".-_[]%" }) return null
        return Regex.escape(host)
    }

    /** path glob：* 匹配任意字符（含 /），? 是查询分隔符按字面处理。 */
    private fun pathGlobToRegex(path: String): String {
        val sb = StringBuilder()
        path.forEach { c ->
            when (c) {
                '*' -> sb.append(".*")
                '?' -> sb.append("\\?")
                else -> sb.append(Regex.escape(c.toString()))
            }
        }
        return sb.toString()
    }
}
