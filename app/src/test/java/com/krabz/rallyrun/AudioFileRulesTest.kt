package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class AudioFileRulesTest {
    @Test fun recognisesMp3WithoutMimeMetadata() {
        assertTrue(AudioFileRules.isAudio("Track.MP3", "application/octet-stream"))
    }
    @Test fun recognisesAudioMimeAndOtherCommonFormats() {
        assertTrue(AudioFileRules.isAudio("Track", "audio/mpeg"))
        assertTrue(AudioFileRules.isAudio("Track.m4a", ""))
        assertTrue(AudioFileRules.isAudio("Track.flac", ""))
    }
    @Test fun excludesPhotosAndNonAudioFiles() {
        assertFalse(AudioFileRules.isAudio("cover.jpg", "image/jpeg"))
        assertFalse(AudioFileRules.isAudio("notes.txt", "text/plain"))
    }
}