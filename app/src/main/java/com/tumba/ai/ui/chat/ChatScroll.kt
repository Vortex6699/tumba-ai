package com.tumba.ai.ui.chat

/**
 * Vertical overflow of the final message below the visible area, in pixels.
 *
 * The streaming tail-follow scrolls by this amount instead of calling
 * `LazyListState.scrollToItem`. A position request makes Compose reset the lazy item animator
 * whenever the requested position differs from the current one, and that reset replays the
 * appearance animation of every visible item - the source of the whole-list flicker during
 * generation. A raw scroll (`scrollBy`) does not touch the animator.
 *
 * Returns 0 when the final item is not the last visible one (the user scrolled up) or when it
 * already fits above the bottom content padding.
 */
internal fun tailOverflowPx(
    totalItems: Int,
    lastVisibleIndex: Int,
    lastVisibleOffset: Int,
    lastVisibleSize: Int,
    viewportEndOffset: Int,
    afterContentPadding: Int,
): Int {
    if (totalItems <= 0 || lastVisibleIndex != totalItems - 1) return 0
    val viewportEnd = viewportEndOffset - afterContentPadding
    return (lastVisibleOffset + lastVisibleSize - viewportEnd).coerceAtLeast(0)
}
