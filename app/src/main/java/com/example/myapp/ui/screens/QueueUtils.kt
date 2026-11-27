package com.example.myapp.ui.screens

import com.example.myapp.data.Song

object QueueUtils {
    private const val BYTES_PER_SECOND = 16000L

    fun effectiveDuration(song: Song, savedDuration: Long? = null): Long {
        return savedDuration?.takeIf { it > 0 }
            ?: song.duration.takeIf { it > 0 }
            ?: estimateDuration(song.fileSize)
    }

    private fun estimateDuration(bytes: Long): Long {
        if (bytes <= 0) return 0L
        return (bytes / BYTES_PER_SECOND) * 1000L
    }

    fun matchesSongIdentity(song: Song, raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return song.id.toString() == trimmed ||
            trimmed.toLongOrNull() == song.id ||
            song.uri.toString() == trimmed
    }

    fun buildVisibleQueue(
        songs: List<Song>,
        sortMode: Int,
        currentSongId: Long? = null,
        randomSortSeed: Long = 0L
    ): List<Song> {
        if (songs.isEmpty()) return emptyList()

        val effectiveSortMode = SortMode.values()[sortMode.coerceIn(0, SortMode.values().size - 1)]

        val sorted = when (effectiveSortMode) {
            SortMode.SHORTEST -> songs.sortedBy { effectiveDuration(it) }
            SortMode.LONGEST -> songs.sortedByDescending { effectiveDuration(it) }
            SortMode.NEWEST -> songs.sortedByDescending { it.dateModified }
            SortMode.OLDEST -> songs.sortedBy { it.dateModified }
            SortMode.RANDOM -> randomSorted(songs, randomSortSeed)
        }

        // M10d: No hidden track filtering needed
        if (currentSongId == null) return sorted

        val pinned = sorted.firstOrNull { it.id == currentSongId }
        return if (pinned != null) {
            listOf(pinned) + sorted.filter { it.id != currentSongId }
        } else {
            sorted
        }
    }

    fun findSongIndex(queue: List<Song>, song: Song?): Int {
        if (song == null) return -1
        return queue.indexOfFirst { it.id == song.id || it.uri == song.uri }
    }

    private fun randomSorted(songs: List<Song>, seed: Long): List<Song> {
        return songs.sortedWith(
            compareBy<Song> { song ->
                kotlin.random.Random(seed xor song.uri.toString().hashCode().toLong()).nextLong()
            }.thenBy { it.uri.toString() }
        )
    }

    fun findSongIndexById(queue: List<Song>, songId: Long?): Int {
        if (songId == null) return -1
        return queue.indexOfFirst { it.id == songId }
    }

    fun nextTrack(queue: List<Song>, currentSongId: Long?): Song? {
        if (queue.isEmpty()) return null
        val currentIndex = findSongIndexById(queue, currentSongId)
        return if (currentIndex >= 0) {
            queue.getOrNull(currentIndex + 1)
                ?: queue.firstOrNull { it.id != currentSongId }
        } else {
            queue.firstOrNull()
        }
    }
}
