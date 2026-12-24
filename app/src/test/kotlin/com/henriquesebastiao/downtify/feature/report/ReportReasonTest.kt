package com.henriquesebastiao.downtify.feature.report

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportReasonTest {

    @Test
    fun reasonsMapToServerWireNames() {
        assertEquals("wrong_song", ReportReason.WrongSong.wire)
        assertEquals("wrong_lyrics", ReportReason.WrongLyrics.wire)
        assertEquals("wrong_cover", ReportReason.WrongCover.wire)
        assertEquals("other", ReportReason.Other.wire)
    }
}
