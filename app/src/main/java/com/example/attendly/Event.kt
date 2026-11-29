package com.example.attendly

data class Event(
    val id: String = "",
    val name: String = "",
    val category: String = "",
    val dateTime: String = "",
    val location: String = "",
    val description: String = "",
    val capacity: Int = 0,
    val joinedUsers: List<String> = emptyList(),
    val creatorId: String = "",
    val imageName: String = ""
)