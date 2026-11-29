package com.ekranix.tv

/**
 * M3U / M3U8 (Extended M3U) çalma listesi ayrıştırıcı.
 * Desteklenenler: #EXTINF (tvg-name, tvg-logo, group-title), #EXTGRP,
 * #EXTVLCOPT:http-user-agent ve http-referrer.
 */
object M3uParser {
    private val attrRegex = Regex("""([\w-]+)="([^"]*)"""")
    const val DEFAULT_GROUP = "Diğer"

    fun parse(text: String): List<Channel> {
        val out = mutableListOf<Channel>()
        var name: String? = null
        var logo = ""
        var group = ""
        var userAgent: String? = null
        var referrer: String? = null

        for (raw in text.lineSequence()) {
            val line = raw.trim().removePrefix("﻿")
            when {
                line.isEmpty() -> Unit

                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = attrRegex.findAll(line)
                        .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    logo = attrs["tvg-logo"].orEmpty()
                    group = attrs["group-title"].orEmpty()
                    // Kanal adı, son tırnaktan sonraki ilk virgülden sonra gelir.
                    val comma = line.indexOf(',', line.lastIndexOf('"').coerceAtLeast(0))
                    name = (if (comma >= 0) line.substring(comma + 1).trim() else "")
                        .ifEmpty { attrs["tvg-name"].orEmpty() }
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) ->
                    group = line.substringAfter(':').trim()

                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':')
                    val value = opt.substringAfter('=').trim()
                    when {
                        opt.startsWith("http-user-agent", true) -> userAgent = value
                        opt.startsWith("http-referrer", true) ||
                            opt.startsWith("http-referer", true) -> referrer = value
                    }
                }

                line.startsWith("#") -> Unit

                else -> {
                    out += Channel(
                        name = name?.takeIf { it.isNotBlank() } ?: line.substringAfterLast('/'),
                        url = line,
                        logo = logo,
                        group = group.ifBlank { DEFAULT_GROUP },
                        userAgent = userAgent,
                        referrer = referrer,
                    )
                    name = null; logo = ""; group = ""; userAgent = null; referrer = null
                }
            }
        }
        return out
    }
}
