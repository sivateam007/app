package com.example.musicplayer

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import com.example.musicplayer.ui.theme.MusicplayerTheme
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusicplayerTheme {
                MusicApp()
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MusicApp(viewModel: MusicViewModel = viewModel()) {
    val context = LocalContext.current
    val songs by viewModel.songs
    val playlists by viewModel.playlists
    val currentSong by viewModel.currentSong
    val isPlaying by viewModel.isPlaying
    val currentPosition by viewModel.currentPosition
    val repeatMode by viewModel.repeatMode
    val shuffleMode by viewModel.shuffleMode
    val userName by viewModel.userName
    val selectedFolderUris by viewModel.selectedFolderUris
    val abStart by viewModel.abStart
    val abEnd by viewModel.abEnd

    var searchQuery by remember { mutableStateOf("") }
    var playlistSearchQuery by remember { mutableStateOf("") }
    var showNameDialog by remember { mutableStateOf(false) }
    var tempName by remember { mutableStateOf("") }
    var isPlayerExpanded by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var selectedPlaylistName by remember { mutableStateOf<String?>(null) }
    
    // Selection and Picker States
    var isMultiSelectMode by remember { mutableStateOf(false) }
    val selectedSongIds = remember { mutableStateListOf<Long>() }
    var isPickerMode by remember { mutableStateOf(false) }
    var showFolderPickerByPlaylist by remember { mutableStateOf(false) }
    var showAddToPlaylistDialog by remember { mutableStateOf<List<Long>?>(null) }
    var showManageFoldersDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf<Song?>(null) }
    var showBulkDeleteConfirmDialog by remember { mutableStateOf(false) }

    val selectedPlaylist = playlists.find { it.name == selectedPlaylistName }

    val filteredSongs = remember(songs, searchQuery) {
        if (searchQuery.isBlank()) songs
        else songs.filter {
            it.title.contains(searchQuery, ignoreCase = true) ||
            it.artist.contains(searchQuery, ignoreCase = true) ||
            it.album.contains(searchQuery, ignoreCase = true)
        }
    }

    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val folderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { viewModel.addFolderUri(it) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.loadSongs()
        }
    }

    LaunchedEffect(userName) {
        if (userName == null) {
            showNameDialog = true
        }
    }

    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            viewModel.loadSongs()
        } else {
            permissionLauncher.launch(permission)
        }
    }

    BackHandler(enabled = selectedPlaylist != null || isPlayerExpanded || isMultiSelectMode || isPickerMode || showFolderPickerByPlaylist || showManageFoldersDialog) {
        when {
            isPlayerExpanded -> isPlayerExpanded = false
            showManageFoldersDialog -> showManageFoldersDialog = false
            showFolderPickerByPlaylist -> showFolderPickerByPlaylist = false
            isPickerMode -> {
                isPickerMode = false
                selectedSongIds.clear()
            }
            isMultiSelectMode -> {
                isMultiSelectMode = false
                selectedSongIds.clear()
            }
            selectedPlaylist != null -> {
                selectedPlaylistName = null
                playlistSearchQuery = ""
            }
        }
    }

    if (showNameDialog) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Welcome!") },
            text = {
                Column {
                    Text("Please enter your name to get started:")
                    TextField(
                        value = tempName,
                        onValueChange = { tempName = it },
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (tempName.isNotBlank()) {
                        viewModel.saveUserName(tempName)
                        showNameDialog = false
                    }
                }, onLongClick = {}) {
                    Text("Save")
                }
            }
        )
    }

    if (showCreatePlaylistDialog) {
        var playlistName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("New Playlist") },
            text = {
                TextField(value = playlistName, onValueChange = { playlistName = it }, label = { Text("Playlist Name") })
            },
            confirmButton = {
                Button(onClick = {
                    if (playlistName.isNotBlank()) {
                        viewModel.createPlaylist(playlistName)
                        showCreatePlaylistDialog = false
                    }
                }, onLongClick = {}) { Text("Create") }
            }
        )
    }

    if (showAddToPlaylistDialog != null) {
        AlertDialog(
            onDismissRequest = { showAddToPlaylistDialog = null },
            title = { Text("Add to Playlist") },
            text = {
                LazyColumn {
                    items(playlists) { playlist ->
                        Text(
                            text = playlist.name,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.addSongsToPlaylist(playlist.name, showAddToPlaylistDialog!!)
                                    showAddToPlaylistDialog = null
                                    isMultiSelectMode = false
                                    selectedSongIds.clear()
                                }
                                .padding(16.dp)
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddToPlaylistDialog = null }) { Text("Cancel") } }
        )
    }

    if (showManageFoldersDialog) {
        AlertDialog(
            onDismissRequest = { showManageFoldersDialog = false },
            title = { Text("Manage Music Folders") },
            text = {
                Column {
                    if (selectedFolderUris.isEmpty()) {
                        Text("No folders selected", color = Color.Gray)
                    } else {
                        LazyColumn(modifier = Modifier.height(300.dp)) {
                            items(selectedFolderUris.toList()) { uriString ->
                                val folderName = android.net.Uri.parse(uriString).path?.substringAfterLast("/") ?: "Folder"
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Text(folderName, modifier = Modifier.weight(1f), maxLines = 1)
                                    IconButton(onClick = { viewModel.removeFolderUri(uriString) }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove Folder", tint = Color.Red)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { folderLauncher.launch(null) },
                        onLongClick = {},
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add New Folder")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManageFoldersDialog = false }) { Text("Done") }
            }
        )
    }

    if (showFolderPickerByPlaylist && selectedPlaylist != null) {
        val allFolders = remember(songs) { songs.map { it.folderPath }.distinct() }
        AlertDialog(
            onDismissRequest = { showFolderPickerByPlaylist = false },
            title = { Text("Select Folder") },
            text = {
                LazyColumn(modifier = Modifier.height(400.dp)) {
                    items(allFolders) { folderPath ->
                        val folderName = folderPath.substringAfterLast("/")
                        val songCount = songs.count { it.folderPath == folderPath }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                val folderSongIds = songs.filter { it.folderPath == folderPath }.map { it.id }
                                viewModel.addSongsToPlaylist(selectedPlaylist.name, folderSongIds)
                                showFolderPickerByPlaylist = false
                            }.padding(12.dp)
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = Color.Gray)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(folderName, fontWeight = FontWeight.Bold)
                                Text("$songCount songs", fontSize = 12.sp, color = Color.Gray)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFolderPickerByPlaylist = false }) { Text("Close") }
            }
        )
    }

    if (showDeleteConfirmDialog != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = null },
            title = { Text("Delete Song Permanently?") },
            text = { Text("This will permanently delete the file from your device. This action cannot be undone.") },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteSongPermanently(showDeleteConfirmDialog!!)
                    showDeleteConfirmDialog = null
                }, onLongClick = {}) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = null }) { Text("Cancel") }
            }
        )
    }

    if (showBulkDeleteConfirmDialog && selectedPlaylist != null) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirmDialog = false },
            title = { Text("Remove Multiple Songs?") },
            text = { Text("Are you sure you want to remove ${selectedSongIds.size} songs from this playlist?") },
            confirmButton = {
                Button(onClick = {
                    viewModel.removeSongsFromPlaylist(selectedPlaylist.name, selectedSongIds.toList())
                    showBulkDeleteConfirmDialog = false
                    isMultiSelectMode = false
                    selectedSongIds.clear()
                }, onLongClick = {}) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirmDialog = false }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            Surface(shadowElevation = 4.dp) {
                Column(
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.surface)
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (selectedPlaylist != null || isMultiSelectMode || isPickerMode) {
                            IconButton(onClick = { 
                                when {
                                    isPickerMode -> {
                                        isPickerMode = false
                                        selectedSongIds.clear()
                                    }
                                    isMultiSelectMode -> {
                                        isMultiSelectMode = false
                                        selectedSongIds.clear()
                                    }
                                    else -> {
                                        selectedPlaylistName = null
                                        playlistSearchQuery = ""
                                    }
                                }
                            }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                            }
                        }
                        
                        Text(
                            text = when {
                                isPickerMode -> "Select Songs"
                                isMultiSelectMode -> "${selectedSongIds.size} Selected"
                                selectedPlaylist != null -> selectedPlaylist.name
                                userName != null -> "Welcome $userName"
                                else -> "Welcome"
                            },
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        
                        if (isPickerMode && selectedPlaylist != null) {
                            TextButton(onClick = {
                                if (selectedSongIds.size == songs.size) selectedSongIds.clear()
                                else {
                                    selectedSongIds.clear()
                                    selectedSongIds.addAll(songs.map { it.id })
                                }
                            }) {
                                Text(if (selectedSongIds.size == songs.size) "Deselect All" else "Select All")
                            }
                            IconButton(onClick = {
                                viewModel.addSongsToPlaylist(selectedPlaylist.name, selectedSongIds.toList())
                                isPickerMode = false
                                selectedSongIds.clear()
                            }) {
                                Icon(Icons.Default.Check, contentDescription = "Add Selected")
                            }
                        } else if (isMultiSelectMode) {
                            TextButton(onClick = {
                                val targetList = if (selectedPlaylist != null) {
                                    val basePlaylistSongs = songs.filter { selectedPlaylist.songIds.contains(it.id) }
                                    if (playlistSearchQuery.isBlank()) basePlaylistSongs
                                    else basePlaylistSongs.filter {
                                        it.title.contains(playlistSearchQuery, ignoreCase = true) ||
                                        it.artist.contains(playlistSearchQuery, ignoreCase = true) ||
                                        it.album.contains(playlistSearchQuery, ignoreCase = true)
                                    }
                                } else filteredSongs
                                
                                if (selectedSongIds.size == targetList.size) selectedSongIds.clear()
                                else {
                                    selectedSongIds.clear()
                                    selectedSongIds.addAll(targetList.map { it.id })
                                }
                            }) {
                                val targetListSize = if (selectedPlaylist != null) {
                                    val basePlaylistSongs = songs.filter { selectedPlaylist.songIds.contains(it.id) }
                                    if (playlistSearchQuery.isBlank()) basePlaylistSongs.size
                                    else basePlaylistSongs.count {
                                        it.title.contains(playlistSearchQuery, ignoreCase = true) ||
                                        it.artist.contains(playlistSearchQuery, ignoreCase = true) ||
                                        it.album.contains(playlistSearchQuery, ignoreCase = true)
                                    }
                                } else filteredSongs.size
                                Text(if (selectedSongIds.size == targetListSize) "Deselect All" else "Select All")
                            }
                            IconButton(onClick = {
                                if (selectedPlaylist != null) {
                                    showBulkDeleteConfirmDialog = true
                                } else {
                                    showAddToPlaylistDialog = selectedSongIds.toList()
                                }
                            }) {
                                Icon(
                                    if (selectedPlaylist != null) Icons.Default.Delete else Icons.Default.PlaylistAdd,
                                    contentDescription = null
                                )
                            }
                        } else if (selectedPlaylist != null) {
                            IconButton(onClick = { showFolderPickerByPlaylist = true }) {
                                Icon(Icons.Default.CreateNewFolder, contentDescription = "Add Folder")
                            }
                            IconButton(onClick = { isPickerMode = true }) {
                                Icon(Icons.Default.Add, contentDescription = "Add Songs")
                            }
                        } else {
                            IconButton(onClick = { showManageFoldersDialog = true }) {
                                Icon(Icons.Default.FolderSpecial, contentDescription = "Manage Folders")
                            }
                            if (selectedTab == 1) {
                                IconButton(onClick = { showCreatePlaylistDialog = true }) {
                                    Icon(Icons.Default.Add, contentDescription = "Create Playlist")
                                }
                            }
                        }
                    }
                    
                    if (!isMultiSelectMode && !isPickerMode) {
                        val currentQuery = if (selectedPlaylist != null) playlistSearchQuery else searchQuery
                        OutlinedTextField(
                            value = currentQuery,
                            onValueChange = { if (selectedPlaylist != null) playlistSearchQuery = it else searchQuery = it },
                            placeholder = { Text(if (selectedPlaylist != null) "Search in playlist..." else "Search songs, artists...") },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (currentQuery.isNotEmpty()) {
                                    IconButton(onClick = { if (selectedPlaylist != null) playlistSearchQuery = "" else searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = null)
                                    }
                                }
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium
                        )
                    }

                    if (selectedPlaylist == null && !isMultiSelectMode && !isPickerMode) {
                        TabRow(selectedTabIndex = selectedTab) {
                            Tab(selected = selectedTab == 0, onClick = { 
                                selectedTab = 0
                                isMultiSelectMode = false
                                selectedSongIds.clear()
                            }, text = { Text("All Songs") })
                            Tab(selected = selectedTab == 1, onClick = { 
                                selectedTab = 1
                                isMultiSelectMode = false
                                selectedSongIds.clear()
                            }, text = { Text("Playlists") })
                        }
                    }
                }
            }
        },
        bottomBar = {
            currentSong?.let { song ->
                if (!isPlayerExpanded) {
                    MiniPlayer(
                        song = song,
                        isPlaying = isPlaying,
                        currentPosition = currentPosition,
                        onTogglePlayback = { viewModel.togglePlayback() },
                        onNext = { viewModel.playNext() },
                        onPrevious = { viewModel.playPrevious() },
                        onClick = { isPlayerExpanded = true }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (isPickerMode) {
                SongList(
                    songs = songs,
                    isSelectionMode = true,
                    selectedSongIds = selectedSongIds,
                    onSongClick = { song ->
                        if (selectedSongIds.contains(song.id)) selectedSongIds.remove(song.id)
                        else selectedSongIds.add(song.id)
                    },
                    onLongClick = { },
                    onDeletePermanently = {}
                )
            } else if (selectedPlaylist != null) {
                val basePlaylistSongs = songs.filter { selectedPlaylist.songIds.contains(it.id) }
                val playlistSongs = if (playlistSearchQuery.isBlank()) basePlaylistSongs
                else basePlaylistSongs.filter {
                    it.title.contains(playlistSearchQuery, ignoreCase = true) ||
                    it.artist.contains(playlistSearchQuery, ignoreCase = true) ||
                    it.album.contains(playlistSearchQuery, ignoreCase = true)
                }
                
                PlaylistDetail(
                    playlistSongs = playlistSongs,
                    isMultiSelectMode = isMultiSelectMode,
                    selectedSongIds = selectedSongIds,
                    onSongClick = { song ->
                        if (isMultiSelectMode) {
                            if (selectedSongIds.contains(song.id)) selectedSongIds.remove(song.id)
                            else selectedSongIds.add(song.id)
                        } else {
                            viewModel.playSong(song, playlistSongs)
                        }
                    },
                    onLongClick = { song ->
                        isMultiSelectMode = true
                        selectedSongIds.add(song.id)
                    },
                    onRemoveSong = { viewModel.removeSongFromPlaylist(selectedPlaylist.name, it.id) },
                    onAddClick = { isPickerMode = true }
                )
            } else if (selectedTab == 0) {
                SongList(
                    songs = filteredSongs,
                    isSelectionMode = isMultiSelectMode,
                    selectedSongIds = selectedSongIds,
                    onSongClick = { song ->
                        if (isMultiSelectMode) {
                            if (selectedSongIds.contains(song.id)) selectedSongIds.remove(song.id)
                            else selectedSongIds.add(song.id)
                        } else {
                            viewModel.playSong(song)
                        }
                    },
                    onLongClick = { song ->
                        isMultiSelectMode = true
                        selectedSongIds.add(song.id)
                    },
                    onDeletePermanently = { showDeleteConfirmDialog = it }
                )
            } else {
                PlaylistList(
                    playlists = playlists,
                    onPlaylistClick = { selectedPlaylistName = it.name },
                    onDeletePlaylist = { viewModel.deletePlaylist(it) }
                )
            }

            if (isPlayerExpanded && currentSong != null) {
                ExpandedPlayer(
                    song = currentSong!!,
                    queue = if (selectedPlaylist != null) {
                        songs.filter { selectedPlaylist.songIds.contains(it.id) }
                    } else songs,
                    isPlaying = isPlaying,
                    currentPosition = currentPosition,
                    repeatMode = repeatMode,
                    shuffleMode = shuffleMode,
                    abStart = abStart,
                    abEnd = abEnd,
                    onTogglePlayback = { viewModel.togglePlayback() },
                    onNext = { viewModel.playNext() },
                    onPrevious = { viewModel.playPrevious() },
                    onSeek = { viewModel.seekTo(it) },
                    onToggleRepeat = { viewModel.toggleRepeatMode() },
                    onToggleShuffle = { viewModel.toggleShuffleMode() },
                    onToggleAB = { viewModel.toggleABRepeat() },
                    onClearAB = { viewModel.clearAB() },
                    onSongInQueueClick = { 
                        val activeQueue = if (selectedPlaylist != null) {
                            songs.filter { selectedPlaylist.songIds.contains(it.id) }
                        } else songs
                        viewModel.playSong(it, activeQueue) 
                    },
                    onClose = { isPlayerExpanded = false }
                )
            }
        }
    }
}

@Composable
fun MiniPlayer(
    song: Song,
    isPlaying: Boolean,
    currentPosition: Long,
    onTogglePlayback: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClick: () -> Unit
) {
    Surface(
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth().height(76.dp).clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column {
            LinearProgressIndicator(
                progress = { (currentPosition.toFloat() / song.duration.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(text = song.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(text = song.artist, fontSize = 12.sp, color = Color.Gray, maxLines = 1)
                }
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPrevious) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Previous")
                    }
                    IconButton(onClick = onTogglePlayback) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    IconButton(onClick = onNext) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next")
                    }
                }
            }
        }
    }
}

@Composable
fun ExpandedPlayer(
    song: Song,
    queue: List<Song>,
    isPlaying: Boolean,
    currentPosition: Long,
    repeatMode: Int,
    shuffleMode: Boolean,
    abStart: Long?,
    abEnd: Long?,
    onTogglePlayback: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleAB: () -> Unit,
    onClearAB: () -> Unit,
    onSongInQueueClick: (Song) -> Unit,
    onClose: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.padding(24.dp).statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.Start)) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(32.dp))
            }
            
            Spacer(modifier = Modifier.weight(0.5f))
            
            // Large Title
            Text(
                text = song.title,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                lineHeight = 32.sp,
                modifier = Modifier.fillMaxWidth()
            )
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Artist
            Text(
                text = song.artist,
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            // Album / Movie Name
            Text(
                text = "Album: ${song.album}",
                fontSize = 15.sp,
                color = Color.Gray,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            
            // Folder Path (Often contains source/movie info)
            val folderName = song.folderPath.substringAfterLast("/")
            Text(
                text = "From: $folderName",
                fontSize = 14.sp,
                color = Color.Gray.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
            
            Spacer(modifier = Modifier.weight(1f))

            if (abStart != null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (abEnd != null) "A-B Looping: ${formatTime(abStart)} - ${formatTime(abEnd)}" 
                                   else "Start A marked at ${formatTime(abStart)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (abEnd != null) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Default.Loop, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            Slider(
                value = currentPosition.toFloat(),
                onValueChange = { onSeek(it.toLong()) },
                valueRange = 0f..song.duration.toFloat().coerceAtLeast(1f),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = formatTime(currentPosition), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(text = formatTime(song.duration), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(onClick = onToggleRepeat) {
                    val icon = when (repeatMode) {
                        Player.REPEAT_MODE_ONE -> Icons.Default.RepeatOne
                        Player.REPEAT_MODE_ALL -> Icons.Default.Repeat
                        else -> Icons.Default.Repeat
                    }
                    Icon(icon, contentDescription = null, tint = if (repeatMode == Player.REPEAT_MODE_OFF) Color.Gray else MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                }
                
                IconButton(onClick = onPrevious) { 
                    Icon(Icons.Default.SkipPrevious, contentDescription = null, modifier = Modifier.size(48.dp)) 
                }
                
                Surface(
                    onClick = onTogglePlayback,
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp)
                        )
                    }
                }
                
                IconButton(onClick = onNext) { 
                    Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(48.dp)) 
                }
                
                IconButton(onClick = onToggleShuffle) {
                    Icon(Icons.Default.Shuffle, contentDescription = null, tint = if (shuffleMode) MaterialTheme.colorScheme.primary else Color.Gray, modifier = Modifier.size(28.dp))
                }
            }
            
            Spacer(modifier = Modifier.height(24.dp))
            
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("A-B Loop", fontSize = 14.sp, color = Color.Gray)
                Spacer(Modifier.width(8.dp))
                ControlIconButton(
                    icon = Icons.Default.AvTimer,
                    contentDescription = "A-B Repeat",
                    onClick = onToggleAB,
                    onLongClick = onClearAB,
                    tint = when {
                        abEnd != null -> MaterialTheme.colorScheme.primary
                        abStart != null -> MaterialTheme.colorScheme.secondary
                        else -> Color.Gray
                    },
                    modifier = Modifier.size(48.dp)
                )
            }
            
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ControlIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    tint: Color = LocalContentColor.current,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                role = androidx.compose.ui.semantics.Role.Button
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Button(
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: androidx.compose.ui.graphics.Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            enabled = enabled
        ),
        shape = shape,
        color = if (enabled) colors.containerColor else colors.disabledContainerColor,
        contentColor = if (enabled) colors.contentColor else colors.disabledContentColor,
    ) {
        Row(
            Modifier.defaultMinSize(minWidth = ButtonDefaults.MinWidth, minHeight = ButtonDefaults.MinHeight).padding(ButtonDefaults.ContentPadding),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SongList(
    songs: List<Song>,
    isSelectionMode: Boolean,
    selectedSongIds: List<Long>,
    onSongClick: (Song) -> Unit,
    onLongClick: (Song) -> Unit,
    onDeletePermanently: (Song) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(songs) { song ->
            Row(
                modifier = Modifier.fillMaxWidth()
                    .combinedClickable(
                        onClick = { onSongClick(song) },
                        onLongClick = { onLongClick(song) }
                    )
                    .background(if (selectedSongIds.contains(song.id)) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isSelectionMode) {
                    Checkbox(checked = selectedSongIds.contains(song.id), onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = song.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(text = "${song.album} • ${song.artist}", fontSize = 14.sp, color = Color.Gray)
                }
                // Red delete button removed from here
            }
        }
    }
}

@Composable
fun PlaylistList(playlists: List<Playlist>, onPlaylistClick: (Playlist) -> Unit, onDeletePlaylist: (Playlist) -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(playlists) { playlist ->
            Row(modifier = Modifier.fillMaxWidth().clickable { onPlaylistClick(playlist) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = playlist.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(text = "${playlist.songIds.size} songs", fontSize = 14.sp, color = Color.Gray)
                }
                IconButton(onClick = { onDeletePlaylist(playlist) }) { Icon(Icons.Default.Delete, contentDescription = null) }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PlaylistDetail(
    playlistSongs: List<Song>,
    isMultiSelectMode: Boolean,
    selectedSongIds: List<Long>,
    onSongClick: (Song) -> Unit,
    onLongClick: (Song) -> Unit,
    onRemoveSong: (Song) -> Unit,
    onAddClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (playlistSongs.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text("No songs in this playlist", color = Color.Gray)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onAddClick, onLongClick = {}) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Add Songs")
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(playlistSongs) { song ->
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .combinedClickable(
                                onClick = { onSongClick(song) },
                                onLongClick = { onLongClick(song) }
                            )
                            .background(if (selectedSongIds.contains(song.id)) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isMultiSelectMode) {
                            Checkbox(checked = selectedSongIds.contains(song.id), onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = song.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(text = "${song.album} • ${song.artist}", fontSize = 14.sp, color = Color.Gray)
                        }
                        if (!isMultiSelectMode) {
                            IconButton(onClick = { onRemoveSong(song) }) { Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Remove") }
                        }
                    }
                }
            }
        }
    }
}