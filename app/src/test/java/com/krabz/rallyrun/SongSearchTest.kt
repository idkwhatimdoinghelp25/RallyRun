package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class SongSearchTest {
    private val songs = listOf(
        LibrarySong("file-a","Shop Boyz - Party Like A Rockstar (Explicit).m4a",12),
        LibrarySong("file-b","Beyoncé - Déjà Vu.mp3",2),
        LibrarySong("file-c","ACDC - Thunderstruck.mp3",8)
    )
    @Test fun blankQueryReturnsWholeLibrary() { assertEquals(songs,SongSearch.filter(songs,"   ")) }
    @Test fun searchIsCaseInsensitive() { assertEquals(listOf(songs[0]),SongSearch.filter(songs,"PARTY")) }
    @Test fun searchIgnoresAccents() { assertEquals(listOf(songs[1]),SongSearch.filter(songs,"beyonce deja")) }
    @Test fun wordsCanBeInAnyOrder() { assertEquals(listOf(songs[0]),SongSearch.filter(songs,"rockstar  shop")) }
    @Test fun everyWordMustMatch() { assertTrue(SongSearch.filter(songs,"rockstar thunder").isEmpty()) }
    @Test fun noMatchesIsEmpty() { assertTrue(SongSearch.filter(songs,"missing song").isEmpty()) }
    @Test fun filteringPreservesPlaybackIdentityNotListPosition() {
        val match = SongSearch.filter(songs,"thunder").single()
        assertEquals("file-c",match.mediaId)
        assertEquals(8,match.queueIndex)
    }
    @Test fun punctuationIsLiteralNotRegex() { assertEquals(listOf(songs[0]),SongSearch.filter(songs,"(explicit)")) }
    @Test fun emptyLibraryStaysEmpty() { assertTrue(SongSearch.filter(emptyList(),"").isEmpty()) }
}