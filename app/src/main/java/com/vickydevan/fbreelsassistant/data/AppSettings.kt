package com.vickydevan.fbreelsassistant.data

/** How a prepared comment is delivered. */
enum class CommentMode(val storageValue: String) {
    /** Send immediately without asking. */
    AUTO("auto"),

    /** Ask for confirmation through a notification before sending. */
    CONFIRM("confirm"),

    /** Only fill in the comment box, the user sends it manually. */
    MANUAL("manual");

    companion object {
        fun fromStorage(value: String?): CommentMode =
            entries.firstOrNull { it.storageValue == value } ?: CONFIRM
    }
}

/**
 * All user configurable state of the assistant.
 *
 * Safety relevant defaults: comments are disabled and, when enabled, use
 * [CommentMode.CONFIRM] so nothing is posted without an explicit confirmation.
 */
data class AppSettings(
    val autoScrollEnabled: Boolean = true,
    val scrollIntervalSeconds: Int = 8,
    val autoLikeEnabled: Boolean = true,
    val commentsEnabled: Boolean = false,
    val commentDelaySeconds: Int = 5,
    val commentMode: CommentMode = CommentMode.CONFIRM,
    val selectedTemplateId: String? = null,
    val selectedImageUri: String? = null,
) {
    fun normalized(): AppSettings = copy(
        scrollIntervalSeconds = scrollIntervalSeconds.coerceIn(SCROLL_INTERVAL_MIN, SCROLL_INTERVAL_MAX),
        commentDelaySeconds = commentDelaySeconds.coerceIn(COMMENT_DELAY_MIN, COMMENT_DELAY_MAX),
    )

    fun hasAnyAutomationEnabled(): Boolean =
        autoScrollEnabled || autoLikeEnabled || commentsEnabled

    companion object {
        const val SCROLL_INTERVAL_MIN = 3
        const val SCROLL_INTERVAL_MAX = 60
        const val COMMENT_DELAY_MIN = 0
        const val COMMENT_DELAY_MAX = 60
    }
}
