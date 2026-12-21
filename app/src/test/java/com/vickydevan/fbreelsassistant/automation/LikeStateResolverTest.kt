package com.vickydevan.fbreelsassistant.automation

import org.junit.Assert.assertEquals
import org.junit.Test

class LikeStateResolverTest {

    @Test
    fun `plain like label is not liked`() {
        assertEquals(
            LikeState.NOT_LIKED,
            LikeStateResolver.resolve("Like", null, isChecked = false, isSelected = false),
        )
    }

    @Test
    fun `unlike label means already liked`() {
        assertEquals(
            LikeState.LIKED,
            LikeStateResolver.resolve("Unlike", null, isChecked = false, isSelected = false),
        )
    }

    @Test
    fun `liked label means already liked`() {
        assertEquals(
            LikeState.LIKED,
            LikeStateResolver.resolve("Liked", null, isChecked = false, isSelected = false),
        )
    }

    @Test
    fun `checked or selected state means liked`() {
        assertEquals(
            LikeState.LIKED,
            LikeStateResolver.resolve(null, null, isChecked = true, isSelected = false),
        )
        assertEquals(
            LikeState.LIKED,
            LikeStateResolver.resolve("Like", null, isChecked = false, isSelected = true),
        )
    }

    @Test
    fun `indonesian labels are understood`() {
        assertEquals(
            LikeState.NOT_LIKED,
            LikeStateResolver.resolve("Suka", null, isChecked = false, isSelected = false),
        )
        assertEquals(
            LikeState.LIKED,
            LikeStateResolver.resolve("Batal suka", null, isChecked = false, isSelected = false),
        )
    }

    @Test
    fun `state description is considered`() {
        assertEquals(
            LikeState.LIKED,
            LikeStateResolver.resolve(null, "Sudah suka", isChecked = false, isSelected = false),
        )
    }

    @Test
    fun `unknown when nothing matches`() {
        assertEquals(
            LikeState.UNKNOWN,
            LikeStateResolver.resolve("Comment", null, isChecked = false, isSelected = false),
        )
        assertEquals(
            LikeState.UNKNOWN,
            LikeStateResolver.resolve(null, null, isChecked = false, isSelected = false),
        )
    }
}
