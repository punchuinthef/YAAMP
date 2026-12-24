package com.punchuinthef.yaamp.playback

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class RepeatModeTest {
    @Test fun repeatCyclesOffQueueSongOff() {
        assertEquals(Player.REPEAT_MODE_ALL, nextRepeatMode(Player.REPEAT_MODE_OFF))
        assertEquals(Player.REPEAT_MODE_ONE, nextRepeatMode(Player.REPEAT_MODE_ALL))
        assertEquals(Player.REPEAT_MODE_OFF, nextRepeatMode(Player.REPEAT_MODE_ONE))
        assertEquals("Repeat queue", repeatModeLabel(Player.REPEAT_MODE_ALL))
        assertEquals("Repeat song", repeatModeLabel(Player.REPEAT_MODE_ONE))
        assertEquals("Repeat off", repeatModeLabel(Player.REPEAT_MODE_OFF))
    }
}
