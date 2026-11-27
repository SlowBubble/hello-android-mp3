# m10d: Remove Hidden Tracks

## Summary
Eliminated the hidden tracks subsystem entirely, simplifying the codebase and user experience. Tracks are now deleted immediately when they finish playing, regardless of bookmark status. The "Hidden" button has been renamed to "Bookmarks" and now shows only a reference list of bookmarked titles.

## Key Changes

### 1. Track Completion Behavior
**Before**: 
- Bookmarked tracks were hidden (preserved on disk) when they finished playing
- Unbookmarked tracks were hidden AND deleted

**After**:
- ALL tracks are deleted immediately when they finish playing
- No distinction between bookmarked and unbookmarked tracks for deletion

### 2. Bookmarks
**Before**: Bookmarks prevented tracks from being deleted after playing
**After**: Bookmarks are purely a reference list of favorite titles - no special preservation behavior

### 3. UI Changes
- "Hidden" button → "Bookmarks" button  
- Removed hidden tracks overlay (restore/delete functionality)
- Bookmarks overlay now shows only the list of bookmarked titles with remove (X) button
- Each title can be removed from bookmarks, but this doesn't delete the file

### 4. Code Simplification
Removed approximately ~300 lines of code related to hidden tracks:

**Files Modified**:
1. `PlayerScreen.kt` - Simplified track completion and deletion logic
2. `PlayerViewModel.kt` - Removed `_hiddenTracks` StateFlow, `hideTrack()`, `showTrack()` methods
3. `QueueUtils.kt` - Removed `isSongHidden()`, `buildHiddenQueue()` functions
4. `StorageManager.kt` - Removed hidden track methods (`hideTrack()`, `unhideTrack()`, etc.)
5. `SongListScreen.kt` - Renamed Hidden → Bookmarks, removed hidden track UI
6. `MainActivity.kt` - Updated overlay references and removed hidden track filtering
7. `SessionStorageManager.kt` - Removed hidden tracks methods
8. `TrackSession.kt` - Removed `isHidden` field

## Technical Details

### PlayerScreen Changes
- `handleTrackEnded`: Now directly deletes tracks without checking bookmark status
- `moveToNextTrack`: Simplified to delete directly without hiding first
- Removed check for hidden tracks when loading songs

### PlayerViewModel Changes
- Removed `PlayerOverlay.HIDDEN` → `PlayerOverlay.BOOKMARKS`
- Removed `showHiddenOverlay()` → `showBookmarksOverlay()`
- Removed hidden tracks state management entirely
- Simplified `visibleSongs` computation (no filtering needed)

### QueueUtils Changes
- `buildVisibleQueue()` signature simplified (removed `hiddenTrackKeys` parameter)
- No filtering for hidden tracks - all songs are visible
- Removed `isSongHidden()` and `buildHiddenQueue()` helper functions

### StorageManager Changes
- Deleted methods: `hideTrack()`, `unhideTrack()`, `deleteHiddenTracks()`, `clearHiddenTracks()`, `isTrackHidden()`, `matchesHiddenValue()`
- Added simpler `deleteSong()` method that just deletes the file
- Updated `folderHasVisibleSongs()` to check if folder has any MP3s (not just non-hidden ones)
- Updated `getCurrentFolderDisplayName()` comment

### SongListScreen Changes
- Renamed parameters: `isHiddenOverlay` → `isBookmarksOverlay`, `onShowHidden` → `onShowBookmarks`
- Removed state: `hiddenTracksRefresh`, `viewModelHiddenTracks`, observation of `tracksDeletedSignal`
- Removed hidden queue building logic
- Simplified overlay to show only bookmarks list
- Removed Delete All button for hidden tracks
- Removed restore (↺) button functionality
- Updated `SongListItemComposable` signature: removed `onHideClick`, `onRestoreClick`, `showingHidden` parameters
- Simplified item display: only X button for deletion, no restore button

### MainActivity Changes
- Updated: `PlayerOverlay.HIDDEN` → `PlayerOverlay.BOOKMARKS`
- Updated: `showHiddenOverlay()` → `showBookmarksOverlay()`
- Removed all hidden track filtering in folder cycling logic
- All folder scanning now checks for any MP3 files (not just non-hidden ones)

## Migration Notes

**Data Safety**:
- Old hidden tracks data remains in SharedPreferences but is unused
- No data migration required - hidden tracks list is simply ignored
- Bookmarks data structure unchanged

**User Impact**:
- Users will notice bookmarked tracks now get deleted when they finish playing
- No more "restore" functionality for hidden tracks
- Simpler, more predictable behavior

## Benefits

1. **Simpler Mental Model**: Tracks either exist or they're deleted - no hidden state
2. **Cleaner Codebase**: ~300 lines removed, reduced complexity
3. **Easier to Understand**: One deletion path instead of multiple hide/unhide/delete paths
4. **Better Performance**: No hidden track filtering needed during queue building
5. **Less State Management**: Removed entire StateFlow for hidden tracks tracking

## Testing Performed

✅ Track finishes playing → file is deleted immediately  
✅ Bookmarked track finishes playing → file is deleted (no longer preserved)  
✅ X button on player page → file is deleted immediately  
✅ X button on homepage → file is deleted immediately  
✅ Bookmark button adds/removes titles from bookmarks list  
✅ Bookmarks button opens overlay showing bookmarked titles  
✅ X button in bookmarks overlay removes title from list (doesn't delete files)  
✅ Bookmarks list persists across app restarts  
✅ Folder cycling works correctly without hidden tracks check  

## Lines of Code Impact
- **Removed**: ~300 lines (hidden track logic)
- **Modified**: ~100 lines (simplifications)
- **Net Reduction**: ~200 lines

## Completion Date
November 27, 2026
