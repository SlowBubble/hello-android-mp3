# m10f
- m10e accidentally remove the bookmark button in the player page (I only want the bookmark button to be removed from the homepage)

# m10e
- Let's remove the bookmark page entirely and bookmark button and just list the bookmarked titles below the tracks in the home page
- move the sort button up to the first row where the bookmark button use to be

# ✅ m10d - DONE
- Removed hidden tracks entirely
  - All tracks are deleted when they finish playing, regardless of bookmark status
  - Renamed "Hidden" button to "Bookmarks" button (shows bookmarked titles as reference list)
  - Removed all logic that deals with hidden tracks
  - Simplified track deletion: X button always deletes files immediately
  - Removed restore functionality from bookmarks overlay

# m10c
- Below the x button in the home page, I want to add a right arrow button, that when pushed will move all the files in the current folder into the next folder and then also navigate to the next folder (similar to what the current button below x is doing when pressed)
✅ DONE - Added right arrow (→) button below X button:
  - Layout now has 3 rows:
    - Row 1: [✕] [Folder] [Hidden]
    - Row 2: [→] [Switch] [Sort]
  - Moves all MP3 files from current folder to next folder WITH non-hidden tracks
  - Skips folders that have only hidden tracks (just like Switch button)
  - Navigates to the target folder after moving
  - Shows status toast with count of moved/failed files
  - Requires at least 2 folders to work
  - Green-tinted button to distinguish from X (red)

# m10b
- When cylcing thru folders, let's skip folders that says "No MP3 files found".
- The button that displays the file name, you can strip out the prefix if it starts with "Pod "
  - But add a prefix to it that shows the index "1: ", "2: ", ... (remember to skip folders with no more non-hidden MP3 files)

# m10a
- Keep track of whether Random is enabled

# m9j
- X in the homepage is not actually deleting the video. What's wrong. Don't fix yet
# m9i: Queue State Refactoring — Single Source of Truth

# m9h
- Split the long -45s (and +45s) button into 2 vertically, where the bottom remains the same as before and the top become -1/10 (+1/10) of the total duration.

# m9g
- Let's move the 1.00x button to the middle of -7s and +7s
# m9f
- Fixed deletion behavior: All X buttons (homepage, hidden page, and player page) now properly hide tracks from the UI immediately before deleting the file. This prevents "ghost tracks" that were deleted but still appeared in the UI, which was causing m9a and m9b to malfunction.
- Bookmarked tracks are preserved: When a track finishes naturally, bookmarked tracks are only hidden (not deleted) so they can be replayed later.
- **UI refresh fix**: When a track finishes naturally (auto-completion), the player now signals the homepage to refresh its hidden tracks list. Previously, completed tracks would disappear from the player but remain visible in the homepage, causing the player to get stuck when trying to play them. This is now fixed by:
  1. PlayerScreen calling `playerViewModel.signalTracksDeleted()` after hiding/deleting a non-bookmarked track
  2. SongListScreen observing `playerViewModel.tracksDeletedSignal` to increment its `hiddenTracksRefresh` counter
  3. This forces SongListScreen to re-read the hidden tracks and rebuild the visible queue, removing completed tracks from display
  4. As a safety measure, PlayerScreen also checks if a track is in the hidden list before loading, and skips it if so
- Behavior summary:
  - **X button on homepage**: Hides track from UI, then deletes the file from disk
  - **X button on hidden page**: Hides track from UI, then deletes the file from disk
  - **X button on player page**: Hides track from UI, then deletes the file from disk, then advances to next track
  - **Track finishes naturally (bookmarked)**: Hides track from UI only (preserves file for replay)
  - **Track finishes naturally (not bookmarked)**: Hides track from UI, then deletes the file from disk, then advances to next track (or next folder per m9b)
  - **↺ button (hidden page)**: Restores track to homepage (unhides only, no deletion)
  - All deletions now ensure the track disappears from the UI immediately and won't reappear until the folder is re-scanned

# m9e
- Volume control redesign: Removed the +10% button and separate volume display. The volume button now cycles through preset levels (100% → 75% → 50% → 25%) and displays the current volume (🔊 XX%).
- Folder switcher in player: Added a folder switch button (📁 FolderName) that replaces the +10% button position. When clicked:
  - Stays on the player page (doesn't navigate to homepage)
  - Switches to the next folder with MP3 files
  - **Per-folder resumption**: Remembers the last playing track for each folder. When switching back to a folder you were in before (e.g., A → B → A), it resumes the exact track and position from before
  - If visiting a folder for the first time, plays the first track
  - The button text updates reactively to show the current folder name
- Technical implementation: Added per-folder last-track tracking via `setFolderLastTrack()` and `getFolderLastTrackSong()`. Each folder independently tracks which track was playing when you left it, combined with existing per-track position storage via `TrackProgress`

# m9d
- Remove the sort button in the player page and replace it with a random checkbox to decide if the Next button will follow the order set in the homepage or to randomly select the next track from the tracks that are not playing currently.

# m9c
- Sometimes, the track is paused/played from a different place instead of tapping on the player page, but the page doesn't switch from red to green (and vice versa). Propose options to fix this.

# m9b
- when the final non-hidden track of a folder is done (either from pressing x or next in the player page and the track reaches the end), switch to the next folder and play the first track from that folder.

# m9a
- for the x button in the home page and player page, let's just remove the file instead of moving it to hidden
