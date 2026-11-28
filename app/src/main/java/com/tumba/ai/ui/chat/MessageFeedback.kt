package com.tumba.ai.ui.chat

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Local-only thumbs feedback. Stored in a small preference file keyed by message id, so it
 * survives restarts without touching the Room schema or sending anything anywhere.
 */
@Stable
class MessageFeedbackState(private val preferences: SharedPreferences) {

    var ratings by mutableStateOf(load())
        private set

    fun rating(messageId: Long): Int = ratings[messageId] ?: 0

    fun toggle(messageId: Long, value: Int) {
        val next = ratings.toMutableMap()
        if (next[messageId] == value) {
            next.remove(messageId)
            preferences.edit().remove(key(messageId)).apply()
        } else {
            next[messageId] = value
            preferences.edit().putInt(key(messageId), value).apply()
        }
        ratings = next
    }

    private fun load(): Map<Long, Int> = preferences.all.mapNotNull { (storedKey, storedValue) ->
        val id = storedKey.removePrefix(PREFIX).toLongOrNull()
        val value = storedValue as? Int
        if (id != null && value != null) id to value else null
    }.toMap()

    private fun key(messageId: Long): String = "$PREFIX$messageId"

    private companion object {
        const val PREFIX = "message_"
    }
}

@Composable
fun rememberMessageFeedback(): MessageFeedbackState {
    val context = LocalContext.current
    return remember(context) {
        MessageFeedbackState(
            context.getSharedPreferences("message_feedback", Context.MODE_PRIVATE),
        )
    }
}
