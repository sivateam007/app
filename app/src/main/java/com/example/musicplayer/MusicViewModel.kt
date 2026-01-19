package com.example.musicplayer

import android.app.Application
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("MusicPrefs", Context.MODE_PRIVATE)
    
    private val _userName = mutableStateOf(prefs.getString("user_name", null))
    val userName: State<String?> = _userName

    private val _selectedFolderUris = mutableStateOf(prefs.getStringSet("selected_folder_uris", emptySet()) ?: emptySet())
    val selectedFolderUris: State<Set<String>> = _selectedFolderUris

    private val _songs = mutableStateOf<List<Song>>(emptyList())
    val songs: State<List<Song>> = _songs

    private val _playlists = mutableStateOf<List<Playlist>>(loadPlaylistsFromPrefs())
    val playlists: State<List<Playlist>> = _playlists

    private val _currentSong = mutableStateOf<Song?>(null)
    val currentSong: State<Song?> = _currentSong

    private val _isPlaying = mutableStateOf(false)
    val isPlaying: State<Boolean> = _isPlaying

    private val _repeatMode = mutableStateOf(prefs.getInt("repeat_mode", Player.REPEAT_MODE_OFF))
    val repeatMode: State<Int> = _repeatMode

    private val _shuffleMode = mutableStateOf(prefs.getBoolean("shuffle_mode", false))
    val shuffleMode: State<Boolean> = _shuffleMode

    private val _currentPosition = mutableLongStateOf(0L)
    val currentPosition: State<Long> = _currentPosition

    private val _abStart = mutableStateOf<Long?>(null)
    val abStart: State<Long?> = _abStart

    private val _abEnd = mutableStateOf<Long?>(null)
    val abEnd: State<Long?> = _abEnd

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    init {
        val sessionToken = SessionToken(application, ComponentName(application, MusicService::class.java))
        controllerFuture = MediaController.Builder(application, sessionToken).buildAsync()
        controllerFuture?.addListener({
            mediaController = controllerFuture?.get()
            mediaController?.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _isPlaying.value = isPlaying
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    val currentId = mediaItem?.mediaId?.toLongOrNull()
                    _currentSong.value = _songs.value.find { it.id == currentId }
                    clearAB()
                }

                override fun onRepeatModeChanged(repeatMode: Int) {
                    _repeatMode.value = repeatMode
                    prefs.edit().putInt("repeat_mode", repeatMode).apply()
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    _shuffleMode.value = shuffleModeEnabled
                    prefs.edit().putBoolean("shuffle_mode", shuffleModeEnabled).apply()
                }
            })
            
            mediaController?.repeatMode = _repeatMode.value
            mediaController?.shuffleModeEnabled = _shuffleMode.value

            startProgressUpdate()
            if (_songs.value.isNotEmpty()) {
                syncMediaItems()
            }
        }, MoreExecutors.directExecutor())
        
        loadSongs()
    }

    private fun loadPlaylistsFromPrefs(): List<Playlist> {
        return try {
            val jsonString = prefs.getString("playlists", "[]")
            val jsonArray = JSONArray(jsonString)
            val list = mutableListOf<Playlist>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val name = obj.getString("name")
                val idsArray = obj.getJSONArray("songIds")
                val ids = mutableListOf<Long>()
                for (j in 0 until idsArray.length()) {
                    ids.add(idsArray.getLong(j))
                }
                list.add(Playlist(name, ids))
            }
            list
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun savePlaylistsToPrefs() {
        val jsonArray = JSONArray()
        _playlists.value.forEach { playlist ->
            val obj = JSONObject()
            obj.put("name", playlist.name)
            val idsArray = JSONArray()
            playlist.songIds.forEach { idsArray.put(it) }
            obj.put("songIds", idsArray)
            jsonArray.put(obj)
        }
        prefs.edit().putString("playlists", jsonArray.toString()).apply()
    }

    fun createPlaylist(name: String) {
        if (_playlists.value.any { it.name == name }) return
        val newList = _playlists.value.toMutableList()
        newList.add(Playlist(name))
        _playlists.value = newList
        savePlaylistsToPrefs()
    }

    fun deletePlaylist(playlist: Playlist) {
        val newList = _playlists.value.toMutableList()
        newList.removeAll { it.name == playlist.name }
        _playlists.value = newList
        savePlaylistsToPrefs()
    }

    fun addSongsToPlaylist(playlistName: String, songIds: List<Long>) {
        val newList = _playlists.value.map {
            if (it.name == playlistName) {
                val updatedIds = it.songIds.toMutableSet()
                updatedIds.addAll(songIds)
                it.copy(songIds = updatedIds.toList())
            } else it
        }
        _playlists.value = newList
        savePlaylistsToPrefs()
    }

    fun removeSongsFromPlaylist(playlistName: String, songIds: List<Long>) {
        val newList = _playlists.value.map {
            if (it.name == playlistName) {
                it.copy(songIds = it.songIds.filter { id -> !songIds.contains(id) })
            } else it
        }
        _playlists.value = newList
        savePlaylistsToPrefs()
    }

    fun removeSongFromPlaylist(playlistName: String, songId: Long) {
        removeSongsFromPlaylist(playlistName, listOf(songId))
    }

    fun deleteSongPermanently(song: Song) {
        viewModelScope.launch {
            try {
                val file = File(song.contentUri.path ?: return@launch)
                if (file.exists() && file.delete()) {
                    // Remove from library
                    val newSongs = _songs.value.toMutableList()
                    newSongs.removeAll { it.id == song.id }
                    _songs.value = newSongs
                    
                    // Remove from all playlists
                    val newPlaylists = _playlists.value.map { playlist ->
                        playlist.copy(songIds = playlist.songIds.filter { it != song.id })
                    }
                    _playlists.value = newPlaylists
                    savePlaylistsToPrefs()
                    
                    // Update player queue
                    syncMediaItems()
                }
            } catch (e: Exception) {
                // Handle error or permission issues
            }
        }
    }

    fun saveUserName(name: String) {
        prefs.edit().putString("user_name", name).apply()
        _userName.value = name
    }

    fun addFolderUri(uri: Uri) {
        val newSet = _selectedFolderUris.value.toMutableSet()
        newSet.add(uri.toString())
        prefs.edit().putStringSet("selected_folder_uris", newSet).apply()
        _selectedFolderUris.value = newSet
        loadSongs()
    }

    fun removeFolderUri(uriString: String) {
        val newSet = _selectedFolderUris.value.toMutableSet()
        newSet.remove(uriString)
        prefs.edit().putStringSet("selected_folder_uris", newSet).apply()
        _selectedFolderUris.value = newSet
        loadSongs()
    }

    private fun startProgressUpdate() {
        viewModelScope.launch {
            while (isActive) {
                val pos = mediaController?.currentPosition ?: 0L
                _currentPosition.longValue = pos
                
                // A-B Repeat Logic - High precision check (100ms)
                val start = _abStart.value
                val end = _abEnd.value
                if (start != null && end != null && pos >= end) {
                    mediaController?.seekTo(start)
                }
                
                delay(100)
            }
        }
    }

    fun toggleABRepeat() {
        val currentPos = mediaController?.currentPosition ?: 0L
        if (_abStart.value == null) {
            _abStart.value = currentPos
        } else if (_abEnd.value == null) {
            if (currentPos > _abStart.value!!) {
                _abEnd.value = currentPos
                mediaController?.shuffleModeEnabled = false
            } else {
                _abStart.value = currentPos
            }
        } else {
            clearAB()
        }
    }

    fun clearAB() {
        _abStart.value = null
        _abEnd.value = null
    }

    fun loadSongs() {
        val folderUris = _selectedFolderUris.value
        if (folderUris.isEmpty()) {
            _songs.value = emptyList()
            return
        }
        
        viewModelScope.launch {
            val songList = mutableListOf<Song>()
            val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.DATA
            )
            
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.MIME_TYPE} = 'audio/mpeg'"
            val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

            getApplication<Application>().contentResolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val dataCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)

                while (cursor.moveToNext()) {
                    val data = cursor.getString(dataCol)
                    if (folderUris.any { isPathInFolder(data, it) }) {
                        val id = cursor.getLong(idCol)
                        val title = cursor.getString(titleCol) ?: "Unknown"
                        val artist = cursor.getString(artistCol) ?: "Unknown Artist"
                        val album = cursor.getString(albumCol) ?: "Unknown Album"
                        val duration = cursor.getLong(durCol)
                        val folderPath = File(data).parent ?: ""
                        val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                        songList.add(Song(id, title, artist, album, duration, contentUri, folderPath))
                    }
                }
            }
            _songs.value = songList
            syncMediaItems()
        }
    }

    private fun isPathInFolder(filePath: String, folderUriString: String): Boolean {
        val decodedUri = Uri.decode(folderUriString)
        val pathSegment = decodedUri.split(":").lastOrNull() ?: return false
        return filePath.contains(pathSegment)
    }

    private fun syncMediaItems() {
        val controller = mediaController ?: return
        val mediaItems = _songs.value.map { song ->
            MediaItem.Builder().setMediaId(song.id.toString()).setUri(song.contentUri).build()
        }
        controller.setMediaItems(mediaItems)
    }

    fun playSong(song: Song, customPlaylist: List<Song>? = null) {
        val targetPlaylist = customPlaylist ?: _songs.value
        val mediaItems = targetPlaylist.map { s ->
            MediaItem.Builder().setMediaId(s.id.toString()).setUri(s.contentUri).build()
        }
        mediaController?.let {
            it.setMediaItems(mediaItems)
            val index = targetPlaylist.indexOf(song)
            if (index != -1) {
                it.seekTo(index, 0L)
                it.prepare()
                it.play()
                _currentSong.value = song
            }
        }
    }

    fun togglePlayback() {
        if (mediaController?.isPlaying == true) mediaController?.pause() else mediaController?.play()
    }

    fun playNext() = mediaController?.seekToNext()
    fun playPrevious() = mediaController?.seekToPrevious()
    fun seekTo(position: Long) = mediaController?.seekTo(position)

    fun toggleRepeatMode() {
        val nextMode = when (_repeatMode.value) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        mediaController?.repeatMode = nextMode
    }

    fun toggleShuffleMode() {
        if (_abEnd.value == null) {
            mediaController?.shuffleModeEnabled = !_shuffleMode.value
        }
    }

    override fun onCleared() {
        super.onCleared()
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }
}
