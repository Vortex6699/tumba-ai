package com.tumba.ai.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression guards for the streaming tail-follow.
 *
 * The follow effect must scroll by the measured overflow (a raw scroll) instead of requesting a
 * new scroll position: `LazyListState.scrollToItem` resets the lazy item animator whenever the
 * requested position cannot be honoured, and that reset replayed the fade-in of every visible
 * message - the whole-list flicker reported during generation.
 */
class ChatScrollTest {

    @Test
    fun tailItemBelowViewportReturnsExactOverflow() {
        val overflow = tailOverflowPx(
            totalItems = 3,
            lastVisibleIndex = 2,
            lastVisibleOffset = 500,
            lastVisibleSize = 200,
            viewportEndOffset = 648,
            afterContentPadding = 0,
        )

        assertEquals(52, overflow)
    }

    @Test
    fun fullyVisibleTailDoesNotScroll() {
        val overflow = tailOverflowPx(
            totalItems = 3,
            lastVisibleIndex = 2,
            lastVisibleOffset = 100,
            lastVisibleSize = 100,
            viewportEndOffset = 648,
            afterContentPadding = 16,
        )

        assertEquals(0, overflow)
    }

    @Test
    fun bottomContentPaddingIsExcludedFromTheViewport() {
        val overflow = tailOverflowPx(
            totalItems = 2,
            lastVisibleIndex = 1,
            lastVisibleOffset = 560,
            lastVisibleSize = 100,
            viewportEndOffset = 648,
            afterContentPadding = 16,
        )

        assertEquals(28, overflow)
    }

    @Test
    fun noFollowWhenTheTailIsNotTheLastVisibleItem() {
        // The user scrolled up: the final message is not visible, so it must not be followed.
        val overflow = tailOverflowPx(
            totalItems = 8,
            lastVisibleIndex = 5,
            lastVisibleOffset = 500,
            lastVisibleSize = 200,
            viewportEndOffset = 648,
            afterContentPadding = 0,
        )

        assertEquals(0, overflow)
    }

    @Test
    fun emptyListNeverScrolls() {
        val overflow = tailOverflowPx(
            totalItems = 0,
            lastVisibleIndex = -1,
            lastVisibleOffset = 0,
            lastVisibleSize = 0,
            viewportEndOffset = 648,
            afterContentPadding = 0,
        )

        assertEquals(0, overflow)
    }
}
