package com.vickydevan.fbreelsassistant.automation

import java.util.Locale

/**
 * Identifies a Reel from the visible texts of its screen.
 *
 * Facebook does not expose a stable Reel id through accessibility nodes, so we
 * compare the visible token set of the current screen with the token sets of
 * recently handled Reels. The comparison is deliberately biased towards
 * "same Reel": a false positive only skips an action, while a false negative
 * could like or comment twice.
 */
object ReelSignature {

    /** Two screenshots are considered the same Reel at or above this score. */
    const val SIMILARITY_THRESHOLD = 0.5

    private const val MIN_TOKEN_LENGTH = 3
    private val SPLIT_REGEX = Regex("[^\\p{L}\\p{N}]+")

    /** Accessibility labels of UI chrome; they do not identify a Reel. */
    private val IGNORED_TOKENS = setOf(
        "like", "likes", "comment", "comments", "share", "send", "reel", "reels",
        "more", "follow", "following", "audio", "original", "sponsored",
        "play", "pause", "mute", "unmute", "view", "views",
        "suka", "komentar", "bagikan", "kirim", "selengkapnya", "ikuti", "mengikuti",
        "bersponsor", "tayangan", "lihat", "profil", "profile", "balas", "reply",
    )

    /** Builds a token set from visible texts. Numbers-only tokens are dropped. */
    fun tokens(texts: Iterable<String>): Set<String> =
        texts.asSequence()
            .flatMap { it.lowercase(Locale.ROOT).split(SPLIT_REGEX).asSequence() }
            .map { it.trim() }
            .filter { token ->
                token.length >= MIN_TOKEN_LENGTH &&
                    token.first().isLetter() &&
                    token !in IGNORED_TOKENS
            }
            .toSet()

    /** Jaccard similarity; 0 when either set is empty. */
    fun similarity(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersection = a.count { it in b }
        val union = a.size + b.size - intersection
        return if (union == 0) 0.0 else intersection.toDouble() / union
    }

    fun isSameReel(a: Set<String>, b: Set<String>): Boolean =
        a.isNotEmpty() && b.isNotEmpty() && similarity(a, b) >= SIMILARITY_THRESHOLD
}

/**
 * Bounded, similarity aware memory of handled Reels.
 * Pure Kotlin so it can be unit tested and safely persisted.
 */
class ReelHistory(private val maxEntries: Int = 120) {

    private val entries = ArrayDeque<Set<String>>()

    fun isKnown(tokens: Set<String>): Boolean =
        tokens.isNotEmpty() && entries.any { ReelSignature.isSameReel(it, tokens) }

    fun remember(tokens: Set<String>) {
        if (tokens.isEmpty()) return
        entries.removeAll { ReelSignature.isSameReel(it, tokens) }
        entries.addLast(tokens)
        while (entries.size > maxEntries) entries.removeFirst()
    }

    fun snapshot(): List<Set<String>> = entries.toList()

    fun load(saved: List<Set<String>>) {
        entries.clear()
        saved.filter { it.isNotEmpty() }.takeLast(maxEntries).forEach { entries.addLast(it) }
    }

    fun clear() = entries.clear()

    fun size(): Int = entries.size
}

/** Line based codec. Tokens only contain letters/digits, so `,` and `\n` are safe. */
object ReelHistoryCodec {

    fun encode(signatures: List<Set<String>>): String =
        signatures.filter { it.isNotEmpty() }
            .joinToString("\n") { it.joinToString(",") }

    fun decode(raw: String?): List<Set<String>> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .map { line -> line.split(',').filter { it.isNotBlank() }.toSet() }
            .filter { it.isNotEmpty() }
            .toList()
    }
}
