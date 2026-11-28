package com.tumba.ai.ui.util

import com.tumba.ai.domain.model.Message
import com.tumba.ai.domain.model.MessageRole

/**
 * Plain-text transcript used by the system share sheet. Kept in one place so sharing a chat
 * from the drawer and from the chat header produce exactly the same text.
 */
fun buildTranscript(title: String, messages: List<Message>): String = buildString {
    append(title)
    messages.forEach { message ->
        if (message.content.isBlank()) return@forEach
        append("\n\n")
        append(
            when (message.role) {
                MessageRole.USER -> "You"
                MessageRole.ASSISTANT -> "TUMBA"
                MessageRole.SYSTEM -> "System"
            },
        )
        append(": ")
        append(message.content)
    }
}
