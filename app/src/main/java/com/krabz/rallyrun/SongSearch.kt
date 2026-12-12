package com.krabz.rallyrun

import java.text.Normalizer
import java.util.Locale

data class LibrarySong(val mediaId: String, val title: String, val queueIndex: Int) {
    val searchKey: String = SongSearch.normalize(title)
}

object SongSearch {
    private val marks = Regex("\\p{M}+")
    fun normalize(value: String): String = marks.replace(Normalizer.normalize(value, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)
    fun filter(songs: List<LibrarySong>, query: String): List<LibrarySong> {
        val terms = normalize(query).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (terms.isEmpty()) songs else songs.filter { song -> terms.all { it in song.searchKey } }
    }
}