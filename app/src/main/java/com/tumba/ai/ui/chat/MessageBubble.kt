package com.tumba.ai.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tumba.ai.R
import com.tumba.ai.domain.model.Message
import com.tumba.ai.domain.model.MessageRole
import com.tumba.ai.domain.model.MessageStatus
import com.tumba.ai.ui.components.LoadingDots
import com.tumba.ai.ui.components.SourceBadge
import com.tumba.ai.ui.components.TumbaMark
import com.tumba.ai.ui.markdown.MarkdownText
import java.io.File

@Composable
fun MessageBubble(
    message: Message,
    overrideContent: String?,
    canRegenerate: Boolean,
    canEdit: Boolean,
    isLocalModel: Boolean,
    rating: Int,
    onCopy: (String) -> Unit,
    onRegenerate: () -> Unit,
    onShare: (String) -> Unit,
    onRate: (Int) -> Unit,
    onEdit: () -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = overrideContent ?: message.content
    if (message.role == MessageRole.USER) {
        UserMessage(
            content = content,
            message = message,
            canEdit = canEdit,
            onCopy = onCopy,
            onEdit = onEdit,
            onImageClick = onImageClick,
            modifier = modifier,
        )
    } else {
        AssistantMessage(
            content = content,
            message = message,
            canRegenerate = canRegenerate,
            isLocalModel = isLocalModel,
            rating = rating,
            onCopy = onCopy,
            onRegenerate = onRegenerate,
            onShare = onShare,
            onRate = onRate,
            modifier = modifier,
        )
    }
}

@Composable
private fun UserMessage(
    content: String,
    message: Message,
    canEdit: Boolean,
    onCopy: (String) -> Unit,
    onEdit: () -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
    ) {
        if (message.attachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                message.attachments.forEach { attachment ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .size(104.dp)
                            .clickable { onImageClick(attachment.path) },
                    ) {
                        AsyncImage(
                            model = File(attachment.path),
                            contentDescription = stringResource(R.string.chat_fullscreen_image),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        if (content.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 20.dp,
                    bottomEnd = 6.dp,
                    bottomStart = 20.dp,
                ),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                SelectionContainer {
                    Text(
                        text = content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.padding(top = 4.dp, end = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (content.isNotBlank()) {
                CompactAction(
                    icon = Icons.Rounded.ContentCopy,
                    description = stringResource(R.string.action_copy),
                    onClick = { onCopy(content) },
                )
            }
            if (canEdit) {
                CompactAction(
                    icon = Icons.Rounded.Edit,
                    description = stringResource(R.string.chat_edit_message),
                    onClick = onEdit,
                )
            }
        }
    }
}

@Composable
private fun AssistantMessage(
    content: String,
    message: Message,
    canRegenerate: Boolean,
    isLocalModel: Boolean,
    rating: Int,
    onCopy: (String) -> Unit,
    onRegenerate: () -> Unit,
    onShare: (String) -> Unit,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth()) {
        TumbaMark(size = 26.dp, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.label_tumba),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                SourceBadge(local = isLocalModel)
            }
            Spacer(Modifier.size(7.dp))

            if (content.isBlank()) {
                if (message.status == MessageStatus.STREAMING) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LoadingDots()
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.chat_generating),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.chat_message_failed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else {
                MarkdownText(markdown = content)

                if (message.status == MessageStatus.STREAMING) {
                    Box(modifier = Modifier.padding(top = 11.dp)) {
                        LoadingDots()
                    }
                }
            }

            when (message.status) {
                MessageStatus.CANCELLED -> StatusNote(
                    text = stringResource(R.string.chat_stopped),
                    icon = Icons.Rounded.StopCircle,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                MessageStatus.ERROR -> StatusNote(
                    text = stringResource(R.string.chat_message_failed),
                    icon = Icons.Rounded.ErrorOutline,
                    tint = MaterialTheme.colorScheme.error,
                )

                else -> Unit
            }

            if (content.isNotBlank() && message.status != MessageStatus.STREAMING) {
                Row(
                    modifier = Modifier.padding(top = 4.dp, start = 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactAction(
                        icon = Icons.Rounded.ContentCopy,
                        description = stringResource(R.string.action_copy),
                        onClick = { onCopy(content) },
                    )
                    CompactAction(
                        icon = Icons.Rounded.ThumbUp,
                        description = stringResource(R.string.chat_feedback_helpful),
                        selected = rating == 1,
                        onClick = { onRate(1) },
                    )
                    CompactAction(
                        icon = Icons.Rounded.ThumbDown,
                        description = stringResource(R.string.chat_feedback_not_helpful),
                        selected = rating == -1,
                        onClick = { onRate(-1) },
                    )
                    CompactAction(
                        icon = Icons.Rounded.Share,
                        description = stringResource(R.string.action_share),
                        onClick = { onShare(content) },
                    )
                    if (canRegenerate) {
                        CompactAction(
                            icon = Icons.Rounded.Refresh,
                            description = stringResource(R.string.chat_regenerate),
                            onClick = onRegenerate,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    val tint = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(34.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun StatusNote(
    text: String,
    icon: ImageVector,
    tint: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}

@Composable
fun TypingDots() {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        LoadingDots()
    }
}
