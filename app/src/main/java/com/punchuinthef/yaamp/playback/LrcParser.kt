package com.punchuinthef.yaamp.playback

internal data class LrcLine(val timeMs: Long?, val text: String)
internal data class LrcDocument(val lines: List<LrcLine>, val metadata: Map<String, String>)

internal object LrcParser {
    private val timestamp = Regex("""^\[(\d{1,6}):([0-5]\d)(?:[.:](\d{1,3}))?\]""")
    private val tag = Regex("""^\[([A-Za-z][A-Za-z0-9_-]*):(.*)\]$""")
    private val malformed = Regex("""^\[\d+:""")

    fun parse(source: String): LrcDocument {
        val metadata = linkedMapOf<String, String>()
        val lines = mutableListOf<LrcLine>()
        for (raw in source.removePrefix("\uFEFF").lineSequence()) {
            var rest = raw.trim()
            if (rest.isEmpty()) continue
            val meta = tag.matchEntire(rest)
            if (meta != null) {
                metadata[meta.groupValues[1].lowercase(java.util.Locale.ROOT)] = meta.groupValues[2].trim()
                continue
            }
            val times = mutableListOf<Long>()
            while (true) {
                val match = timestamp.find(rest) ?: break
                val (minutes, seconds, fraction) = match.destructured
                times.add(minutes.toLong() * 60000 + seconds.toLong() * 1000 +
                    fraction.padEnd(3, '0').toLong())
                rest = rest.substring(match.range.last + 1).trimStart()
            }
            if (malformed.containsMatchIn(rest)) continue
            if (times.isNotEmpty()) {
                times.forEach { lines.add(LrcLine(it, rest)) }
            } else if (rest.isNotBlank() && !rest.startsWith("[")) {
                lines.add(LrcLine(null, rest))
            }
        }
        // Positive offsets delay timestamps; negative offsets advance them.
        val offset = metadata["offset"]?.toIntOrNull()?.toLong() ?: 0L
        val adjusted = lines.map { line ->
            line.copy(timeMs = line.timeMs?.let { (it + offset).coerceAtLeast(0L) })
        }
        return LrcDocument(adjusted.sortedWith(compareBy { it.timeMs ?: Long.MAX_VALUE }), metadata.toMap())
    }
}

internal fun staticLyricsLines(source: String, plainText: Boolean): List<String> =
    if (plainText) source.removePrefix("\uFEFF").lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
    else LrcParser.parse(source).lines.map { it.text }.filter { it.isNotBlank() }

internal fun LrcDocument.activeLineIndex(positionMs: Long): Int {
    var low = 0
    var high = lines.size - 1
    var active = -1
    while (low <= high) {
        val mid = low + (high - low) / 2
        val time = lines[mid].timeMs
        if (time != null && time <= positionMs) {
            active = mid
            low = mid + 1
        } else high = mid - 1
    }
    return if (active >= 0 && lines[active].text.isNotBlank()) active else -1
}
