package com.henriquesebastiao.downtify.core.model

import java.text.Normalizer

/**
 * A stable key that identifies a song independently of version qualifiers.
 *
 * Used to avoid downloading multiple versions of the same song from the same
 * artist (radio edit, live, acoustic, remix, remaster, etc.). The artist side
 * mirrors the server's lead-artist handling: split on the common collaboration
 * separators, take the lead name, strip featured-artist clauses, and fold case,
 * diacritics and punctuation. The title side additionally strips version
 * qualifiers; if stripping leaves nothing, the original title is used so names
 * like "Intro", "Outro", "Interlude" or "Skit" stay distinct.
 */
fun songVersionKey(artist: String, title: String): String = "${artist.normalizeArtist()}|${title.normalizeTitle()}"

/** Version key for a server-side song row. */
fun RemoteSong.versionKey(): String = songVersionKey(artist, title)

/** Version key for a library track. */
fun Track.versionKey(): String = songVersionKey(displayArtists, displayTitle)

/**
 * Returns the songs that are not already claimed by [libraryTracks] or by an
 * earlier entry in the same list, plus the final claimed-key set.
 *
 * The order of the receiver is preserved; the first occurrence of a version key
 * wins. This lets callers claim top songs first and then skip the same keys
 * when walking the rest of an artist's discography.
 */
fun List<RemoteSong>.deduplicateByVersionKey(
    libraryTracks: List<Track> = emptyList(),
    claimedKeys: Set<String> = emptySet(),
): Pair<List<RemoteSong>, Set<String>> {
    val allClaimed = claimedKeys.toMutableSet()
    allClaimed += libraryTracks.asSequence().map { it.versionKey() }
    val result = mutableListOf<RemoteSong>()
    for (song in this) {
        val key = song.versionKey()
        if (key !in allClaimed) {
            result += song
            allClaimed += key
        }
    }
    return result to allClaimed.toSet()
}

private val ARTIST_SEPARATORS = Regex("""\s*[,;]\s*|\s+&\s+""")

private val FEAT_PARENS = Regex(
    """(?i)[(\[]\s*(?:feat\.?|ft\.?|with\.?|featuring)\s+[^)\]]+[)\]]""",
)
private val FEAT_TAIL = Regex(
    """(?i)(?:\s*[-–—]\s*|\s+)(?:feat\.?|ft\.?|with\.?|featuring)\s+.*$""",
)

private val REMASTER_PARENS = Regex(
    """(?i)[(\[]\s*[^(\]]*remaster[^)\]]*[)\]]""",
)
private val REMASTER_TAIL = Regex(
    """(?i)\s*[-–—]\s*[^-–—]*remaster[^-–—]*$""",
)

private val PARENS_QUALIFIERS = listOf(
    "radio edit",
    "edit",
    "single version",
    "album version",
    "live[^)\\]]*",
    "acoustic[^)\\]]*",
    "unplugged",
    "demo",
    "(?:\\w+\\s+)?remix",
    "(?:\\w+\\s+)?mix",
    "mono",
    "stereo",
    "(?:\\d{4}\\s+)?remaster(?:ed)?",
    "deluxe",
    "from\\s+[^)\\]]*soundtrack",
    "bonus\\s*track",
)

private val DASH_QUALIFIERS = listOf(
    "radio edit",
    "edit",
    "single version",
    "album version",
    "live.*",
    "acoustic.*",
    "unplugged",
    "demo",
    "(?:\\w+\\s+)?remix",
    "(?:\\w+\\s+)?mix",
    "mono",
    "stereo",
    "(?:\\d{4}\\s+)?remaster(?:ed)?",
    "deluxe",
    "from\\s+.*soundtrack",
    "bonus\\s*track",
)

private val PARENS_QUALIFIER = Regex(
    "(?i)\\s*[\\(\\[]\\s*(" + PARENS_QUALIFIERS.joinToString("|") + ")\\s*[\\)\\]]$",
)
private val DASH_QUALIFIER = Regex(
    "(?i)\\s*[-–—]\\s*(" + DASH_QUALIFIERS.joinToString("|") + ")$",
)

private fun String.normalizeArtist(): String {
    var text = FEAT_PARENS.replace(this, " ")
    text = FEAT_TAIL.replace(text, "")
    val lead = text.split(ARTIST_SEPARATORS).firstOrNull { it.isNotBlank() } ?: text
    return lead.fold()
}

private fun String.normalizeTitle(): String {
    var text = FEAT_PARENS.replace(this, " ")
    text = FEAT_TAIL.replace(text, "")
    text = REMASTER_PARENS.replace(text, " ")
    text = REMASTER_TAIL.replace(text, "")
    text = text.trim()
    while (true) {
        val stripped = PARENS_QUALIFIER.replace(text, " ").let {
            DASH_QUALIFIER.replace(it, "")
        }.trim()
        if (stripped == text) break
        text = stripped
    }
    val folded = text.fold()
    return if (folded.isBlank()) this.fold() else folded
}

private fun String.fold(): String = Normalizer.normalize(this, Normalizer.Form.NFD)
    .replace(MARKS, "")
    .lowercase()
    .filter { it.isLetterOrDigit() }

private val MARKS = Regex("""\p{Mn}+""")
