package com.punchuinthef.yaamp.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {
    @Test fun precision() {
        val doc = LrcParser.parse("[00:05.20]One\n[00:09.45]Two\n[00:14.120]Three\n[01:02]Four\n[01:03.4]Five")
        assertEquals(listOf(5200L, 9450L, 14120L, 62000L, 63400L), doc.lines.map { it.timeMs })
    }

    @Test fun multipleTimestampsAndSorting() {
        val doc = LrcParser.parse("[00:20.00][00:02.00]Repeat\n[00:10.00]Middle")
        assertEquals(listOf(2000L, 10000L, 20000L), doc.lines.map { it.timeMs })
        assertEquals(listOf("Repeat", "Middle", "Repeat"), doc.lines.map { it.text })
    }

    @Test fun metadataAndPositiveOffset() {
        val doc = LrcParser.parse("[ar:Artist]\n[00:01.00]Line\n[offset:+250]")
        assertEquals("Artist", doc.metadata["ar"])
        assertEquals(1250L, doc.lines.single().timeMs)
    }

    @Test fun negativeOffsetClampsAtZero() {
        val doc = LrcParser.parse("[offset:-500]\n[00:00.20]First\n[00:01.00]Second")
        assertEquals(listOf(0L, 500L), doc.lines.map { it.timeMs })
    }

    @Test fun plainLyricsAndBom() {
        val doc = LrcParser.parse("\uFEFFFirst\r\n\r\nSecond")
        assertEquals(listOf(LrcLine(null, "First"), LrcLine(null, "Second")), doc.lines)
    }

    @Test fun malformedAndEmptyInput() {
        assertEquals(emptyList<LrcLine>(), LrcParser.parse("").lines)
        assertEquals(listOf(LrcLine(1000L, "Valid")), LrcParser.parse("[00:99.00]Invalid\n[00:01.00]Valid").lines)
    }

    @Test fun timestampedBlankLineIsRetained() {
        assertEquals(listOf(LrcLine(1000L, "")), LrcParser.parse("[00:01.00]").lines)
    }

    @Test fun invalidOffsetIgnored() {
        assertEquals(1000L, LrcParser.parse("[offset:nope]\n[00:01.00]Line").lines.single().timeMs)
    }

    @Test fun staticPlainTextPreservesBracketedHeadings() {
        assertEquals(listOf("[Verse 1]", "First", "Second"), staticLyricsLines("\uFEFF[Verse 1]\r\nFirst\r\n\r\nSecond", true))
    }

    @Test fun staticLrcHidesTimingAndMetadata() {
        assertEquals(listOf("First", "Second"), staticLyricsLines("[ar:Artist]\n[00:01.00]First\n[00:02.00]Second", false))
    }

    @Test fun emptyStaticLyrics() {
        assertEquals(emptyList<String>(), staticLyricsLines(" \n", true))
        assertEquals(emptyList<String>(), staticLyricsLines("[00:01.00]", false))
    }

    @Test fun activeLineFollowsPositionAndSeeks() {
        val doc = LrcParser.parse("[00:01.00]First\n[00:03.00]Second\n[00:05.00]\n[00:07.00]Third")
        assertEquals(-1, doc.activeLineIndex(999))
        assertEquals(0, doc.activeLineIndex(1000))
        assertEquals(1, doc.activeLineIndex(4999))
        assertEquals(-1, doc.activeLineIndex(5000))
        assertEquals(3, doc.activeLineIndex(7000))
        assertEquals(0, doc.activeLineIndex(1500))
    }
    @Test fun untimedLyricsHaveNoActiveLine() {
        assertEquals(-1, LrcParser.parse("Plain text").activeLineIndex(10000))
        assertEquals(-1, LrcParser.parse("").activeLineIndex(10000))
    }
    @Test fun equalTimestampsSelectLastLine() {
        assertEquals(1, LrcParser.parse("[00:01.00]First\n[00:01.00]Second").activeLineIndex(1000))
    }
    @Test fun mixedTimedAndUntimedLyrics() {
        val doc = LrcParser.parse("[00:01.00]First\nUntimed")
        assertEquals(0, doc.activeLineIndex(10000))
    }
}
