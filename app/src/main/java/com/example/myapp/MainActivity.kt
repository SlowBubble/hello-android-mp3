package com.example.myapp

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.*
import androidx.media3.common.util.UnstableApi
import com.example.myapp.data.Song
import com.example.myapp.data.SongScanner
import com.example.myapp.service.PlayerService
import com.example.myapp.ui.screens.FilePickerScreen
import com.example.myapp.ui.screens.SongListScreen
import com.example.myapp.ui.screens.PlayerScreen
import com.example.myapp.ui.theme.MyAppTheme
import com.example.myapp.viewmodel.PlayerViewModel

@OptIn(UnstableApi::class)
@Composable
fun NavigationHost(
    context: android.content.Context,
    navController: NavHostController = rememberNavController(),
    playerViewModel: PlayerViewModel = viewModel()
) {
    // Collect StateFlow as Compose State so the UI recomposes on changes
    val songs by playerViewModel.songs.collectAsState()
    val currentSong by playerViewModel.currentSong.collectAsState()
    val isPlaying by playerViewModel.isPlaying.collectAsState()
    val selectionToken by playerViewModel.selectionToken.collectAsState()
    val overlay by playerViewModel.overlay.collectAsState()

    // Folder picker launcher
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { uri: android.net.Uri? ->
        uri?.let {
            try {
                // Take a persistent permission
                context.contentResolver.takePersistableUriPermission(
                    it,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                
                // Scan folder
                val scanner = SongScanner(context)
                val found = scanner.scanFolderForMp3s(it.toString())
                Log.d("MainActivity", "Found ${found.size} MP3 files")

                if (found.isNotEmpty()) {
                    playerViewModel.setSongs(found)
                    
                    // Save folder URI and add to history
                    val storageManager = com.example.myapp.data.StorageManager(context)
                    storageManager.setFolderUri(it.toString())
                    storageManager.addFolderToHistory(it.toString())
                    
                    // Restore last active track if it exists
                    val lastActiveTrackName = storageManager.getLastActiveTrack()
                    val lastActiveSong = found.find { song ->
                        song.id.toString() == lastActiveTrackName
                    }
                    if (lastActiveSong != null) {
                        playerViewModel.selectSong(lastActiveSong, playing = true)
                    }
                    
                    navController.navigate("songList") {
                        popUpTo("songList") { inclusive = true }
                    }
                } else {
                    Toast.makeText(context, "No MP3 files found in that folder", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e("MainActivity", "Scan error", e)
                Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Auto-load saved folder on app start
    var hasAutoLoaded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasAutoLoaded) {
            hasAutoLoaded = true
            val storageManager = com.example.myapp.data.StorageManager(context)
            // "All" is no longer part of folder cycling; clear any stale flag
            storageManager.setShowAllFolders(false)
            val savedFolder = storageManager.getCurrentFolderUri()
            
            if (savedFolder != null) {
                try {
                    val scanner = SongScanner(context)
                    val found = scanner.scanFolderForMp3s(savedFolder)
                    
                    if (found.isNotEmpty()) {
                        playerViewModel.setSongs(found)
                        
                        // Restore last active track
                        val lastActiveTrackName = storageManager.getLastActiveTrack()
                        val lastActiveSong = found.find { song ->
                            song.id.toString() == lastActiveTrackName
                        }
                        if (lastActiveSong != null) {
                            playerViewModel.selectSong(lastActiveSong, playing = true)
                        }
                        
                        navController.navigate("songList") {
                            popUpTo("start") { inclusive = true }
                        }
                    } else {
                        // Saved folder has no MP3s, launch picker
                        folderPickerLauncher.launch(null)
                    }
                } catch (e: Exception) {
                    Log.e("MainActivity", "Auto-load error", e)
                    // On error, launch picker
                    folderPickerLauncher.launch(null)
                }
            } else {
                // No saved folder, launch picker
                folderPickerLauncher.launch(null)
            }
        }
    }

    // Canonical way to select/open a song: always update the view-model first,
    // then navigate. Old screens should never mutate the active song on their own.
    fun buildSongDebugInfo(song: Song, source: String): String {
        val activeSong = currentSong
        return buildString {
            append("source=$source\n")
            append("clickedSongId=${song.id}\n")
            append("clickedSongUri=${song.uri}\n")
            append("activeSongId=${activeSong?.id ?: "null"}\n")
            append("activeSongUri=${activeSong?.uri ?: "null"}\n")
            append("isPlaying=$isPlaying\n")
            append("selectionToken=$selectionToken\n")
            append("route=${navController.currentDestination?.route ?: "null"}\n")
            append("songsCount=${songs.size}\n")
            append("currentSongNull=${currentSong == null}")
        }
    }

    fun openPlayer(song: Song) {
        try {
            val isSameSelectedSong = currentSong?.id == song.id
            if (isSameSelectedSong && isPlaying) {
                playerViewModel.dismissOverlay()
                return
            }

            playerViewModel.dismissOverlay()
            playerViewModel.selectSong(song, playing = true)
        } catch (t: Throwable) {
            val debugInfo = buildSongDebugInfo(song, "openPlayer")
            Log.e("MainActivity", "openPlayer failed\n$debugInfo", t)
            Toast.makeText(
                context,
                "Pinned-track open failed\n${t::class.simpleName}: ${t.message}\n\nDebug:\n$debugInfo",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Newer selection wins over any stale screen state. Old screens should skip
    // any mutation when their selection token is no longer current.
    fun isCurrentSelection(song: Song): Boolean {
        return playerViewModel.isSelectionCurrent(song.id, selectionToken)
    }

    /**
     * M8e: Cycle to the next folder that actually contains MP3s.
     * M10b: Skip folders with no non-hidden MP3s when cycling.
     *
     * Folders with no MP3s are skipped and we keep cycling forward. The current
     * folder index only moves when a non-empty folder is found, so the UI never
     * ends up pointing at an empty folder while still showing the old songs.
     * 
     * This now shows an overlay instead of clearing the current song, so playback
     * continues uninterrupted while browsing folders.
     */
    fun switchToNextFolder() {
        val storageManager = com.example.myapp.data.StorageManager(context)
        val history = storageManager.getFolderHistory()

        // Need more than one folder to cycle; otherwise there's nowhere to go.
        if (history.size <= 1) return

        // Skip "All" when cycling — only advance through real folders.
        storageManager.setShowAllFolders(false)

        val currentIdx = storageManager.getCurrentFolderIndex()
        val scanner = SongScanner(context)
        val hiddenTracks = storageManager.getHiddenTracks().toSet()

        // Walk forward through every other folder, skipping any with no non-hidden MP3s.
        val foldersToCheck = history.size - 1
        var nextIdx = currentIdx
        var foundSongs: List<Song> = emptyList()
        var checkedCount = 0
        while (foundSongs.isEmpty() && checkedCount < foldersToCheck) {
            nextIdx = (nextIdx + 1) % history.size
            checkedCount++
            try {
                val allSongs = scanner.scanFolderForMp3s(history[nextIdx])
                // Filter out hidden tracks to check if there are any visible songs
                foundSongs = allSongs.filter { song -> !hiddenTracks.contains(song.title) }
            } catch (e: Exception) {
                Log.e("MainActivity", "Switch folder error at index $nextIdx", e)
                // Keep cycling — a folder that errors out is treated like an empty one.
            }
        }

        if (foundSongs.isNotEmpty()) {
            storageManager.setCurrentFolderIndex(nextIdx)
            // Set all songs (not just visible ones) so hidden tracks are still available
            val allSongs = scanner.scanFolderForMp3s(history[nextIdx])
            playerViewModel.setSongs(allSongs)
            // Show overlay instead of clearing the song, so playback continues
            playerViewModel.showFolderSwitchOverlay()
        } else {
            // No folders with visible songs found
            // (folders might have only hidden MP3s)
        }
    }

    /**
     * M9e: Switch folder from player page - stay on player and resume last played track
     * M10b: Skip folders with no non-hidden MP3s when cycling.
     * If returning to a folder, resumes the track that was playing before.
     * If visiting a new folder, plays the first track.
     */
    fun switchToNextFolderFromPlayer() {
        val storageManager = com.example.myapp.data.StorageManager(context)
        val history = storageManager.getFolderHistory()

        // Need more than one folder to cycle
        if (history.size <= 1) {
            Toast.makeText(context, "No other folders available", Toast.LENGTH_SHORT).show()
            return
        }

        // Save the current track as the last active track for the current folder
        val currentFolderUri = storageManager.getCurrentFolderUri()
        val currentSong = playerViewModel.currentSong.value
        if (currentFolderUri != null && currentSong != null) {
            storageManager.setFolderLastTrack(currentFolderUri, currentSong)
            Log.d("MainActivity", "Saved last track for current folder: ${currentSong.title}")
        }

        // Skip "All" when cycling
        storageManager.setShowAllFolders(false)

        val currentIdx = storageManager.getCurrentFolderIndex()
        val scanner = SongScanner(context)
        val hiddenTracks = storageManager.getHiddenTracks().toSet()

        // Walk forward through folders, skipping any with no non-hidden MP3s
        val foldersToCheck = history.size - 1
        var nextIdx = currentIdx
        var foundSongs: List<Song> = emptyList()
        var checkedCount = 0
        while (foundSongs.isEmpty() && checkedCount < foldersToCheck) {
            nextIdx = (nextIdx + 1) % history.size
            checkedCount++
            try {
                val allSongs = scanner.scanFolderForMp3s(history[nextIdx])
                // Filter out hidden tracks to check if there are any visible songs
                foundSongs = allSongs.filter { song -> !hiddenTracks.contains(song.title) }
            } catch (e: Exception) {
                Log.e("MainActivity", "Switch folder from player error at index $nextIdx", e)
            }
        }

        if (foundSongs.isNotEmpty()) {
            // Switch to the next folder
            val nextFolderUri = history[nextIdx]
            storageManager.setCurrentFolderIndex(nextIdx)
            // Set all songs (not just visible ones) so hidden tracks are still available
            val allSongs = scanner.scanFolderForMp3s(nextFolderUri)
            playerViewModel.setSongs(allSongs)
            
            // Try to resume the last active track from this folder, otherwise play first visible track
            val resumeSong = storageManager.getFolderLastTrackSong(nextFolderUri, allSongs) ?: foundSongs.first()
            playerViewModel.selectSong(resumeSong, playing = true)
            
            Log.d("MainActivity", "Switched to folder at index $nextIdx, playing: ${resumeSong.title}")
        } else {
            // No folders with visible songs found
        }
    }

    fun removeCurrentFolderAndCycle() {
        val storageManager = com.example.myapp.data.StorageManager(context)
        val history = storageManager.getFolderHistory()

        // Need at least one folder to be left
        if (history.isEmpty()) {
            Toast.makeText(context, "No folders to remove", Toast.LENGTH_SHORT).show()
            return
        }

        val currentIdx = storageManager.getCurrentFolderIndex()
        storageManager.removeFolderFromHistory(currentIdx)

        val updatedHistory = storageManager.getFolderHistory()
        if (updatedHistory.isEmpty()) {
            Toast.makeText(context, "Removed last folder. Please add a new one.", Toast.LENGTH_SHORT).show()
            playerViewModel.setSongs(emptyList())
            playerViewModel.clearCurrentSong()
            return
        }

        // After removal, cycle to the next available folder with non-hidden songs
        val scanner = SongScanner(context)
        val hiddenTracks = storageManager.getHiddenTracks().toSet()
        val newIdx = storageManager.getCurrentFolderIndex()
        var foundSongs: List<Song> = emptyList()
        var checkedCount = 0
        var nextIdx = newIdx

        // Try to find a folder with non-hidden songs, checking up to the number of remaining folders
        while (foundSongs.isEmpty() && checkedCount < updatedHistory.size) {
            try {
                val allSongs = scanner.scanFolderForMp3s(updatedHistory[nextIdx])
                // Filter out hidden tracks to check if there are any visible songs
                foundSongs = allSongs.filter { song -> !hiddenTracks.contains(song.title) }
            } catch (e: Exception) {
                Log.e("MainActivity", "Remove folder scan error at index $nextIdx", e)
            }
            if (foundSongs.isEmpty() && checkedCount < updatedHistory.size - 1) {
                nextIdx = (nextIdx + 1) % updatedHistory.size
                checkedCount++
            } else {
                break
            }
        }

        if (foundSongs.isNotEmpty()) {
            storageManager.setCurrentFolderIndex(nextIdx)
            // Set all songs (not just visible ones) so hidden tracks are still available
            val allSongs = scanner.scanFolderForMp3s(updatedHistory[nextIdx])
            playerViewModel.setSongs(allSongs)
            // Show overlay instead of clearing the song, so playback continues
            playerViewModel.showFolderSwitchOverlay()
            Toast.makeText(context, "Removed folder, switched to next", Toast.LENGTH_SHORT).show()
        } else {
            // No folders with visible songs found
        }
    }

    /**
     * M10c: Move all files from current folder to next folder, then navigate to next folder
     * Skip folders with no non-hidden tracks when finding the target folder.
     */
    fun moveFilesToNextFolderAndNavigate() {
        val storageManager = com.example.myapp.data.StorageManager(context)
        val history = storageManager.getFolderHistory()

        // Need at least 2 folders to move files between them
        if (history.size < 2) {
            Toast.makeText(context, "Need at least 2 folders to move files", Toast.LENGTH_SHORT).show()
            return
        }

        val currentIdx = storageManager.getCurrentFolderIndex()
        val currentFolderUriStr = history[currentIdx]

        try {
            // Get all MP3 files in the current folder
            val scanner = SongScanner(context)
            val currentSongs = scanner.scanFolderForMp3s(currentFolderUriStr)

            if (currentSongs.isEmpty()) {
                Toast.makeText(context, "No files to move", Toast.LENGTH_SHORT).show()
                switchToNextFolder()
                return
            }

            // Find the next folder with non-hidden tracks (or any folder if all are empty)
            val hiddenTracks = storageManager.getHiddenTracks().toSet()
            var targetIdx = currentIdx
            var foundTarget = false
            var checkedCount = 0
            val foldersToCheck = history.size - 1

            while (!foundTarget && checkedCount < foldersToCheck) {
                targetIdx = (targetIdx + 1) % history.size
                checkedCount++
                
                try {
                    val targetSongs = scanner.scanFolderForMp3s(history[targetIdx])
                    // Check if this folder has any non-hidden tracks
                    val hasVisibleTracks = targetSongs.any { song -> !hiddenTracks.contains(song.title) }
                    
                    if (hasVisibleTracks || checkedCount == foldersToCheck) {
                        // Found a folder with visible tracks, or this is the last option
                        foundTarget = true
                    }
                } catch (e: Exception) {
                    Log.e("MainActivity", "Error checking target folder at index $targetIdx", e)
                    // If we can't check this folder, keep trying
                }
            }

            val targetFolderUriStr = history[targetIdx]
            
            // Parse the folder URIs
            val currentFolderTreeUri = android.net.Uri.parse(currentFolderUriStr)
            val targetFolderTreeUri = android.net.Uri.parse(targetFolderUriStr)
            
            // Get the document IDs for the folders
            val currentFolderDocId = android.provider.DocumentsContract.getTreeDocumentId(currentFolderTreeUri)
            val targetFolderDocId = android.provider.DocumentsContract.getTreeDocumentId(targetFolderTreeUri)
            
            // Build the document URIs for the folders (needed for moveDocument)
            val currentFolderDocUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                currentFolderTreeUri, 
                currentFolderDocId
            )
            val targetFolderDocUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(
                targetFolderTreeUri, 
                targetFolderDocId
            )

            // Move each file to the target folder
            var movedCount = 0
            var failedCount = 0

            currentSongs.forEach { song ->
                try {
                    // Use DocumentsContract.moveDocument to move the file
                    val movedUri = android.provider.DocumentsContract.moveDocument(
                        context.contentResolver,
                        song.uri,                  // Document to move
                        currentFolderDocUri,       // Source parent folder
                        targetFolderDocUri         // Target parent folder
                    )

                    if (movedUri != null) {
                        movedCount++
                        Log.d("MainActivity", "Moved file: ${song.title} to target folder")
                    } else {
                        failedCount++
                        Log.e("MainActivity", "Failed to move file (null result): ${song.title}")
                    }
                } catch (e: Exception) {
                    failedCount++
                    Log.e("MainActivity", "Error moving file: ${song.title}", e)
                }
            }

            // Show result toast
            val message = if (failedCount > 0) {
                "Moved $movedCount file(s), $failedCount failed"
            } else {
                "Moved $movedCount file(s) to next folder"
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

            // Navigate to the target folder (skipping empty folders like switchToNextFolder does)
            switchToNextFolder()

        } catch (e: Exception) {
            Log.e("MainActivity", "Error in moveFilesToNextFolderAndNavigate", e)
            Toast.makeText(context, "Error moving files: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * M9b: When the final track of a folder ends, automatically switch to the next folder
     * M10b: Skip folders with no non-hidden MP3s when advancing.
     * and play the first track from that folder. If there's only one folder or no more folders,
     * return to the song list screen.
     */
    fun onQueueEnded() {
        val storageManager = com.example.myapp.data.StorageManager(context)
        val history = storageManager.getFolderHistory()

        // If only one folder or no folders, go back to song list
        if (history.size <= 1) {
            navController.popBackStack()
            return
        }

        // Try to find the next folder with non-hidden songs
        val currentIdx = storageManager.getCurrentFolderIndex()
        val scanner = SongScanner(context)
        val hiddenTracks = storageManager.getHiddenTracks().toSet()
        var foundSongs: List<Song> = emptyList()
        var nextIdx = currentIdx
        var checkedCount = 0
        val foldersToCheck = history.size - 1

        while (foundSongs.isEmpty() && checkedCount < foldersToCheck) {
            nextIdx = (nextIdx + 1) % history.size
            checkedCount++
            try {
                val allSongs = scanner.scanFolderForMp3s(history[nextIdx])
                // Filter out hidden tracks to check if there are any visible songs
                foundSongs = allSongs.filter { song -> !hiddenTracks.contains(song.title) }
            } catch (e: Exception) {
                Log.e("MainActivity", "Auto-advance folder scan error at index $nextIdx", e)
            }
        }

        if (foundSongs.isNotEmpty()) {
            // Switch to the next folder
            storageManager.setCurrentFolderIndex(nextIdx)
            // Set all songs (not just visible ones) so hidden tracks are still available
            val allSongs = scanner.scanFolderForMp3s(history[nextIdx])
            playerViewModel.setSongs(allSongs)
            
            // Auto-play the first visible track from the new folder
            val firstSong = foundSongs.first()
            playerViewModel.selectSong(firstSong, playing = true)
            Log.d("MainActivity", "Auto-advanced to next folder, playing: ${firstSong.title}")
        } else {
            // No more folders with visible songs, go back to song list
            Log.d("MainActivity", "No more folders with visible songs, returning to song list")
            navController.popBackStack()
        }
    }

    if (currentSong == null) {
        NavHost(navController = navController, startDestination = "start") {
            composable("start") {
                // Empty placeholder screen while loading
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(androidx.compose.ui.graphics.Color(0xFF667eea)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = androidx.compose.ui.graphics.Color.White)
                }
            }

            composable("songList") {
                val storageManager = remember { com.example.myapp.data.StorageManager(context) }
                val folderDisplayName = remember(songs) { storageManager.getCurrentFolderDisplayName() }
                val isShowingAllFolders = remember(songs) { storageManager.isShowAllFolders() }

                SongListScreen(
                    songs = songs,
                    currentSongId = currentSong?.id,
                    onSongClick = { song ->
                        if (currentSong?.uri == song.uri && isPlaying) {
                            playerViewModel.dismissOverlay()
                        } else {
                            openPlayer(song)
                        }
                    },
                    onPinnedTrackClick = { song ->
                        openPlayer(song)
                    },
                    onFolderButtonClick = {
                        folderPickerLauncher.launch(null)
                    },
                    onSwitchButtonClick = { switchToNextFolder() },
                    onRemoveCurrentFolderClick = { removeCurrentFolderAndCycle() },
                    onMoveToNextFolderClick = { moveFilesToNextFolderAndNavigate() },
                    onSongsDeleted = { deletedSongs ->
                        playerViewModel.removeSongs(deletedSongs)
                    },
                    folderDisplayName = folderDisplayName,
                    isShowingAllFolders = isShowingAllFolders,
                    playerViewModel = playerViewModel
                )
            }
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            val storageManager = remember { com.example.myapp.data.StorageManager(context) }
            val hiddenTracks = storageManager.getHiddenTracks()
            val currentSongIndex = songs.indexOfFirst { it.uri == currentSong?.uri }

            PlayerScreen(
                song = currentSong!!,
                isPlaying = isPlaying,
                songs = songs,
                hiddenTracks = hiddenTracks,
                currentSongIndex = currentSongIndex,
                playerViewModel = playerViewModel,
                onPlayPause = { service ->
                    if (isPlaying) {
                        service.pause()
                        // Don't manually set ViewModel state - let the service state propagate back
                    } else {
                        service.play()
                        // Don't manually set ViewModel state - let the service state propagate back
                    }
                },
                onRewind = { service ->
                    val newPos = (service.getCurrentPosition() - 7_000L).coerceAtLeast(0L)
                    service.seekTo(newPos)
                },
                onFastForward = { service ->
                    val duration = service.getDuration()
                    val newPos = (service.getCurrentPosition() + 7_000L)
                        .let { if (duration > 0) it.coerceAtMost(duration) else it }
                    service.seekTo(newPos)
                },
                onRewind45 = { service ->
                    val newPos = (service.getCurrentPosition() - 45_000L).coerceAtLeast(0L)
                    service.seekTo(newPos)
                },
                onFastForward45 = { service ->
                    val duration = service.getDuration()
                    val newPos = (service.getCurrentPosition() + 45_000L)
                        .let { if (duration > 0) it.coerceAtMost(duration) else it }
                    service.seekTo(newPos)
                },
                onBack = {
                    if (overlay != com.example.myapp.viewmodel.PlayerOverlay.NONE) {
                        playerViewModel.dismissOverlay()
                    } else {
                        navController.popBackStack()
                    }
                },
                onShowHome = {
                    if (overlay == com.example.myapp.viewmodel.PlayerOverlay.NONE) {
                        playerViewModel.showHomeOverlay()
                    } else {
                        playerViewModel.dismissOverlay()
                    }
                },
                onTrackHideAndNext = { nextSong ->
                    playerViewModel.setLastLoadedSongUri("")
                    playerViewModel.selectSong(nextSong, playing = true)
                    playerViewModel.dismissOverlay()
                },
                onSkipToNext = { nextSong ->
                    playerViewModel.setLastLoadedSongUri("")
                    playerViewModel.selectSong(nextSong, playing = true)
                    playerViewModel.dismissOverlay()
                },
                onQueueEnded = { onQueueEnded() },
                onSwitchFolder = { switchToNextFolderFromPlayer() }
            )

            if (overlay != com.example.myapp.viewmodel.PlayerOverlay.NONE) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.28f))
                ) {
                    val storageManager = remember { com.example.myapp.data.StorageManager(context) }
                    val folderDisplayName = remember(songs) { storageManager.getCurrentFolderDisplayName() }
                    val isShowingAllFolders = remember(songs) { storageManager.isShowAllFolders() }

                    SongListScreen(
                        songs = songs,
                        currentSongId = currentSong?.id,
                        onSongClick = { song ->
                            // Edge case: clicking a song in folder-B overlay stops old playback and starts new
                            // openPlayer already handles clearing the old song and selecting the new one
                            openPlayer(song)
                        },
                        onPinnedTrackClick = { song ->
                            openPlayer(song)
                        },
                        onFolderButtonClick = {
                            folderPickerLauncher.launch(null)
                        },
                        onSwitchButtonClick = { switchToNextFolder() },
                        onRemoveCurrentFolderClick = { removeCurrentFolderAndCycle() },
                        onMoveToNextFolderClick = { moveFilesToNextFolderAndNavigate() },
                        onSongsDeleted = { deletedSongs ->
                            playerViewModel.removeSongs(deletedSongs)
                        },
                        folderDisplayName = folderDisplayName,
                        isShowingAllFolders = isShowingAllFolders,
                        isHiddenOverlay = overlay == com.example.myapp.viewmodel.PlayerOverlay.HIDDEN,
                        onShowHome = { playerViewModel.showHomeOverlay() },
                        onShowHidden = { playerViewModel.showHiddenOverlay() },
                        playerViewModel = playerViewModel,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 56.dp)
                    )
                }
            }
        }
    }
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logLifecycle("onCreate")
        startService(Intent(this, PlayerService::class.java))

        setContent {
            MyAppTheme {
                NavigationHost(context = this)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        logLifecycle("onStart")
    }

    override fun onResume() {
        super.onResume()
        logLifecycle("onResume")
    }

    override fun onPause() {
        logLifecycle("onPause")
        super.onPause()
    }

    override fun onStop() {
        logLifecycle("onStop")
        super.onStop()
    }

    override fun onDestroy() {
        logLifecycle("onDestroy")
        super.onDestroy()
    }

    private fun logLifecycle(event: String) {
        Log.d(
            "MainActivity",
            "$event pid=${android.os.Process.myPid()} activity=${System.identityHashCode(this)} " +
                "finishing=$isFinishing changingConfigurations=$isChangingConfigurations"
        )
    }

}
