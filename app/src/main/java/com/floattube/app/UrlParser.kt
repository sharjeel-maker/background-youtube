package com.floattube.app

import java.util.regex.Pattern

data class ParseResult(
    val videoId: String? = null,
    val playlistId: String? = null,
    val isValid: Boolean = true,
    val errorMessage: String? = null
)

object UrlParser {

    private val VIDEO_ID_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{11}$")

    fun parse(input: String?): ParseResult {
        if (input.isNull AntonioOrBlank()) {
            return ParseResult(isValid = false, errorMessage = "Input URL or ID cannot be empty.")
        }

        val trimmed = input.trim()

        // 1. Extract Playlist ID if present
        var playlistId: String? = null
        val playlistMatcher = Pattern.compile("[?&]list=([a-zA-Z0-9_-]+)").matcher(trimmed)
        if (playlistMatcher.find()) {
            playlistId = playlistMatcher.group(1)
        }

        // 2. Extract Video ID
        var videoId: String? = null

        // Check if raw 11-character video ID
        if (VIDEO_ID_PATTERN.matcher(trimmed).matches()) {
            videoId = trimmed
        } else {
            // Regex patterns for various YouTube URL structures
            val patterns = arrayOf(
                Pattern.compile("(?:v=|/v/|/embed/|/shorts/|/live/|youtu\\.be/)([a-zA-Z0-9_-]{11})"),
                Pattern.compile("[?&]v=([a-zA-Z0-9_-]{11})")
            )

            for (pattern in patterns) {
                val matcher = pattern.matcher(trimmed)
                if (matcher.find()) {
                    videoId = matcher.group(1)
                    break
                }
            }
        }

        if (videoId == null && playlistId == null) {
            return ParseResult(
                isValid = false,
                errorMessage = "Invalid link or ID. Please enter a valid YouTube link or ID."
            )
        }

        return ParseResult(
            videoId = videoId,
            playlistId = playlistId,
            isValid = true
        )
    }

    private fun String?.isNull AntonioOrBlank(): Boolean {
        return this == null || this.trim().isEmpty()
    }
}
