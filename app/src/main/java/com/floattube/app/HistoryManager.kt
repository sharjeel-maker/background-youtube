package com.floattube.app

import android.content.Context
import android.content.SharedPreferences

class HistoryManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("floattube_history", Context.MODE_PRIVATE)

    fun addLink(url: String) {
        if (url.isBlank()) return
        val currentHistory = getHistory().toMutableList()
        currentHistory.remove(url) // Avoid duplicates
        currentHistory.add(0, url)  // Prepend to top

        // Keep maximum 10 items
        val trimmed = currentHistory.take(10)
        prefs.edit().putString("history_items", trimmed.joinToString("|||")).apply()
    }

    fun getHistory(): List<String> {
        val raw = prefs.getString("history_items", "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split("|||").filter { it.isNotBlank() }
    }

    fun clearHistory() {
        prefs.edit().remove("history_items").apply()
    }
}
