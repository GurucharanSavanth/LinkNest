package com.linknest.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 34)
@OptIn(ExperimentalTestApi::class)
class AccessibilityFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun mainScreens_passAccessibilityChecks() {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText("Inbox").fetchSemanticsNodes().isNotEmpty()
        }
        compose.enableAccessibilityChecks()
        checkAccessibility()
        checkDashboardSemantics()
        compose.onNodeWithContentDescription("Add Website").performClick()
        checkAccessibility()
        compose.onNodeWithText("Create category").performScrollTo().performClick()
        checkAccessibility()
        dismissSheet()
        compose.onNodeWithText("Create Category").assertDoesNotExist()
        compose.onNodeWithContentDescription("Go back").performClick()
        compose.onNodeWithContentDescription("Open advanced search").performClick()
        checkAccessibility()
        val filters = compose.onNodeWithContentDescription("Toggle filters")
        if (filters.fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)) {
            filters.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
        } else {
            filters.performClick()
        }
        val pinned = compose.onNodeWithText("Pinned")
        pinned.assertHasClickAction().assertIsNotSelected()
        pinned.performSemanticsAction(SemanticsActions.OnClick) { it() }
        pinned.assertIsSelected()
        checkAccessibility()
        pinned.performSemanticsAction(SemanticsActions.OnClick) { it() }
        pinned.assertIsNotSelected()
        checkAccessibility()
        compose.onNodeWithContentDescription("Go back").performClick()
        compose.onNodeWithContentDescription("Settings").performClick()
        checkAccessibility()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Background health monitoring"))
        compose.onNodeWithText("Background health monitoring")
            .assertIsToggleable()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assert(hasText("Periodic health checks in background with network constraints."))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Library health"))
        compose.onNodeWithText("Library health").performClick()
        checkLibraryHealthTiles()
        checkAccessibility()
    }

    /** Each count is a button that says what it counts; a count of zero is shown but cannot be opened. */
    private fun checkLibraryHealthTiles() {
        for (label in listOf("Broken", "Needs attention", "Duplicates", "Unsorted")) {
            compose.waitUntil(timeoutMillis = 10_000) {
                compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
            }
            val tile = compose.onNodeWithText(label)
            tile.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assertHeightIsAtLeast(48.dp)
            val spoken = tile.fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
            if (spoken.startsWith("0 ")) tile.assertIsNotEnabled() else tile.assertIsEnabled()
        }
    }

    private fun checkDashboardSemantics() {
        // One layout button, named after the mode it switches to, so exactly one of the two names exists.
        val initiallyGrid = compose.onAllNodesWithContentDescription("List mode").fetchSemanticsNodes().isNotEmpty()
        val (offered, opposite) = if (initiallyGrid) "List mode" to "Grid mode" else "Grid mode" to "List mode"
        switchLayout(offered, opposite)
        checkAccessibility()
        switchLayout(opposite, offered)

        val inbox = compose.onNodeWithText("Inbox")
        val initialState = inbox.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        val toggledState = if (initialState == "Collapsed") "Expanded" else "Collapsed"
        val expectedClickLabel = if (initialState == "Collapsed") "Expand category" else "Collapse category"
        inbox.assert(SemanticsMatcher("Has named category actions") { node ->
            node.config.getOrNull(SemanticsActions.OnClick)?.label == expectedClickLabel
        })
        inbox.performClick()
        waitForInboxState(toggledState)
        checkAccessibility()
        inbox.performClick()
        waitForInboxState(initialState)
        inbox.assert(SemanticsMatcher("Has named category long-click action") { node ->
            node.config.getOrNull(SemanticsActions.OnLongClick)?.label == "Show category actions"
        })
        inbox.performSemanticsAction(SemanticsActions.OnLongClick) { it() }
        compose.onNodeWithText("Rename or recolor").assertIsDisplayed()
        checkAccessibility()
        dismissSheet()
        compose.onNodeWithText("Rename or recolor").assertDoesNotExist()
        inbox.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, initialState))
    }

    private fun switchLayout(offered: String, opposite: String) {
        compose.onNodeWithContentDescription(offered).assertHasClickAction().performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription(opposite).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription(offered).assertDoesNotExist()
    }

    private fun dismissSheet() {
        compose.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.Dismiss) { dismiss ->
            check(dismiss()) { "The bottom sheet rejected its dismiss action" }
        }
        compose.waitForIdle()
    }

    private fun waitForInboxState(state: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onNodeWithText("Inbox").fetchSemanticsNode()
                .config[SemanticsProperties.StateDescription] == state
        }
        compose.onNodeWithText("Inbox")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, state))
    }

    private fun checkAccessibility() {
        compose.waitForIdle()
        compose.onAllNodes(isRoot()).fetchSemanticsNodes().indices.forEach { index ->
            compose.onAllNodes(isRoot())[index].tryPerformAccessibilityChecks()
        }
    }
}
