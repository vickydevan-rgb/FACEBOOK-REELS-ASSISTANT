package com.vickydevan.fbreelsassistant.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelsDetectorLabelsTest {

    @Test
    fun `attach button labels are recognised`() {
        assertTrue(ReelsDetector.matchesAttachLabel("photo"))
        assertTrue(ReelsDetector.matchesAttachLabel("add photo"))
        assertTrue(ReelsDetector.matchesAttachLabel("gambar"))
        assertTrue(ReelsDetector.matchesAttachLabel("lampirkan foto"))
        assertTrue(ReelsDetector.matchesAttachLabel("media"))
    }

    @Test
    fun `avatars and unrelated labels are not attach buttons`() {
        assertFalse(ReelsDetector.matchesAttachLabel("foto profil"))
        assertFalse(ReelsDetector.matchesAttachLabel("profile photo"))
        assertFalse(ReelsDetector.matchesAttachLabel("like"))
        assertFalse(ReelsDetector.matchesAttachLabel(""))
    }

    @Test
    fun `picker confirm labels are recognised`() {
        assertTrue(ReelsDetector.matchesPickerConfirmLabel("done"))
        assertTrue(ReelsDetector.matchesPickerConfirmLabel("selesai"))
        assertTrue(ReelsDetector.matchesPickerConfirmLabel("next"))
        assertTrue(ReelsDetector.matchesPickerConfirmLabel("berikutnya"))
        assertFalse(ReelsDetector.matchesPickerConfirmLabel("photo"))
    }

    @Test
    fun `media tile labels are recognised`() {
        assertTrue(ReelsDetector.matchesMediaTileLabel("photo"))
        assertTrue(ReelsDetector.matchesMediaTileLabel("foto"))
        assertTrue(ReelsDetector.matchesMediaTileLabel("image thumbnail"))
        assertFalse(ReelsDetector.matchesMediaTileLabel("done"))
    }

    @Test
    fun `attached preview labels are recognised`() {
        assertTrue(ReelsDetector.matchesAttachedPreviewLabel("remove photo"))
        assertTrue(ReelsDetector.matchesAttachedPreviewLabel("hapus gambar"))
        assertTrue(ReelsDetector.matchesAttachedPreviewLabel("image attached"))
        assertFalse(ReelsDetector.matchesAttachedPreviewLabel("photo"))
        assertFalse(ReelsDetector.matchesAttachedPreviewLabel("foto profil"))
    }
}
