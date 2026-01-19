package com.example.musicplayer

data class Playlist(
    val name: String,
    val songIds: List<Long> = emptyList()
)
