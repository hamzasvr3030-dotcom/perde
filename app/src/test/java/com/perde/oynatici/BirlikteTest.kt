package com.perde.oynatici

import org.junit.Assert.*
import org.junit.Test

class BirlikteTest {
    private fun d(pos: Long, oynuyor: Boolean, hiz: Float = 1f, t: Long = 1000) = OdaDurumu("Film", 60_000, "", pos, oynuyor, hiz, t)

    @Test fun hedefYoldaGecenSureyiEkler() {
        assertEquals(12_500, d(10_000, true).hedef(3500))
        assertEquals(15_000, d(10_000, true, 2f).hedef(3500))
        assertEquals(10_000, d(10_000, false).hedef(3500))
        assertEquals(10_000, d(10_000, true).hedef(500))       // saat geride: geri gitmez
        assertEquals(60_000, d(59_000, true).hedef(50_000))    // filmin sonunu aşmaz
    }

    @Test fun kodYazimi() {
        val k = OdaKilidi.yeni()
        assertEquals(8, k.length); assertEquals(k, OdaKilidi.sade(OdaKilidi.goster(k).lowercase(java.util.Locale.ROOT)))
        assertEquals("ABCD-2345", OdaKilidi.goster(" abcd 2345"))
    }

    @Test fun sahneAraligi() {
        assertEquals(45_000L..60_000L, Sahne.aralik(60_000, 100_000, 15))
        assertEquals(0L..4_000L, Sahne.aralik(4_000, 100_000, 15))
        assertEquals(85_000L..100_000L, Sahne.aralik(120_000, 100_000, 15))
    }
}
