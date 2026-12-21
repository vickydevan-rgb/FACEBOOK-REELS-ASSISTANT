package com.vickydevan.fbreelsassistant.automation

import java.util.Locale

enum class LikeState { LIKED, NOT_LIKED, UNKNOWN }

/**
 * Decides the Like state of a Reel from accessibility node properties.
 * Pure Kotlin for unit testing; the node values are passed in by the service.
 *
 * The assistant must never unlike. Therefore [LikeState.LIKED] wins whenever
 * there is any hint that the Reel is already liked. If nothing is clear the
 * result is [LikeState.UNKNOWN] and the caller skips the Reel.
 */
object LikeStateResolver {

    private val LIKED_MARKERS = listOf(
        "unlike", "remove like", "liked", "batal suka", "sudah suka",
    )
    private val LIKE_MARKERS = listOf("like", "suka")

    fun resolve(
        contentDescription: String?,
        stateDescription: String?,
        isChecked: Boolean,
        isSelected: Boolean,
    ): LikeState {
        val combined = listOfNotNull(contentDescription, stateDescription)
            .joinToString(" ")
            .trim()
            .lowercase(Locale.ROOT)

        if (isChecked || isSelected) return LikeState.LIKED
        if (LIKED_MARKERS.any { combined.contains(it) }) return LikeState.LIKED
        if (LIKE_MARKERS.any { combined.contains(it) }) return LikeState.NOT_LIKED
        return LikeState.UNKNOWN
    }
}
