package com.vickydevan.fbreelsassistant.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelSignatureTest {

    @Test
    fun `tokens are lowercased and ui chrome is removed`() {
        val tokens = ReelSignature.tokens(
            listOf("Like · Comment · Share", "Beautiful Sunset in Bali")
        )
        assertEquals(setOf("beautiful", "sunset", "bali"), tokens)
    }

    @Test
    fun `numbers and short tokens are ignored`() {
        assertEquals(
            emptySet<String>(),
            ReelSignature.tokens(listOf("1.2K", "12:30", "500", "in")),
        )
    }

    @Test
    fun `similarity is jaccard`() {
        val a = setOf("alpha", "beta", "gamma")
        val b = setOf("beta", "gamma", "delta")
        assertEquals(0.5, ReelSignature.similarity(a, b), 0.0001)
    }

    @Test
    fun `same reel is recognised despite changing counts`() {
        val before = ReelSignature.tokens(
            listOf("Budi Santoso", "Video keren di pantai", "1.2K suka")
        )
        val after = ReelSignature.tokens(
            listOf("Budi Santoso", "Video keren di pantai", "1.3K suka", "Lihat 24 komentar")
        )
        assertTrue(ReelSignature.isSameReel(before, after))
    }

    @Test
    fun `different reels are not merged`() {
        val a = ReelSignature.tokens(listOf("Resep nasi goreng spesial rumahan"))
        val b = ReelSignature.tokens(listOf("Tutorial makeup natural untuk pemula"))
        assertFalse(ReelSignature.isSameReel(a, b))
    }

    @Test
    fun `empty token sets never match`() {
        assertFalse(ReelSignature.isSameReel(emptySet(), emptySet()))
        assertEquals(0.0, ReelSignature.similarity(emptySet(), setOf("a")), 0.0001)
    }

    @Test
    fun `history remembers a reel only once`() {
        val history = ReelHistory(maxEntries = 3)
        val reel = setOf("video", "pantai", "bali")

        assertFalse(history.isKnown(reel))
        history.remember(reel)
        assertTrue(history.isKnown(setOf("video", "pantai", "bali", "keren")))
        assertFalse(history.isKnown(setOf("resep", "nasi", "goreng")))
    }

    @Test
    fun `history stays bounded`() {
        val history = ReelHistory(maxEntries = 2)
        history.remember(setOf("satu", "dua"))
        history.remember(setOf("tiga", "empat"))
        history.remember(setOf("lima", "enam"))

        assertEquals(2, history.size())
    }

    @Test
    fun `history codec round trips`() {
        val signatures = listOf(
            setOf("video", "pantai"),
            setOf("resep", "nasi", "goreng"),
        )
        assertEquals(signatures, ReelHistoryCodec.decode(ReelHistoryCodec.encode(signatures)))
    }

    @Test
    fun `history codec handles blank input`() {
        assertEquals(emptyList<Set<String>>(), ReelHistoryCodec.decode(null))
        assertEquals(emptyList<Set<String>>(), ReelHistoryCodec.decode("  "))
    }
}
