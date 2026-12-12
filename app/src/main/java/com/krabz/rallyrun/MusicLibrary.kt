package com.krabz.rallyrun

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.util.ArrayDeque

data class LocalTrack(val uri: Uri, val title: String)
data class ScanResult(val tracks: List<LocalTrack>, val unreadableFolders: Int, val limited: Boolean)

object AudioFileRules {
    fun isAudio(name: String, mime: String): Boolean = mime.startsWith("audio/") ||
        name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in
            setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "amr")
}

/** Walks only explicitly granted document trees. No whole-device storage permission. */
object MusicLibrary {
    const val MAX_TRACKS = 10000
    fun key(uri: Uri): String = try { "${uri.authority}:${DocumentsContract.getDocumentId(uri)}" } catch (_: Exception) { uri.toString() }
    fun scan(resolver: ContentResolver, roots: List<Uri>, cancelled: () -> Boolean): ScanResult {
        val pending = ArrayDeque<Uri>()
        roots.forEach { root -> pending.add(DocumentsContract.buildDocumentUriUsingTree(root, DocumentsContract.getTreeDocumentId(root))) }
        val seen = mutableSetOf<String>()
        val tracks = linkedMapOf<String, LocalTrack>()
        var unreadable = 0
        var examined = 0
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_FLAGS)
        while (pending.isNotEmpty() && seen.size < 5000 && examined < 100000 && tracks.size < MAX_TRACKS && !cancelled()) {
            val folder = pending.removeFirst()
            if (!seen.add(folder.toString())) continue
            try {
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getDocumentId(folder))
                val cursor = resolver.query(children, projection, null, null, null)
                if (cursor == null) { unreadable++; continue }
                cursor.use {
                    while (it.moveToNext() && examined < 100000 && tracks.size < MAX_TRACKS && !cancelled()) {
                        examined++
                        val uri = DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(0))
                        val name = it.getString(1) ?: "Local track"
                        val mime = it.getString(2) ?: ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (pending.size < 5000) pending.add(uri)
                        } else if ((it.getInt(3) and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT) == 0 && AudioFileRules.isAudio(name, mime)) {
                            tracks[key(uri)] = LocalTrack(uri, name.take(250))
                        }
                    }
                }
            } catch (_: Exception) { unreadable++ }
        }
        return ScanResult(tracks.values.sortedBy { it.title.lowercase(java.util.Locale.ROOT) }, unreadable,
            pending.isNotEmpty() || examined >= 100000 || tracks.size >= MAX_TRACKS)
    }
}