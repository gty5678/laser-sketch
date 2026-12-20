package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.ProjectCardState
import com.example.boschlaser.ui.ProjectFilter
import com.example.boschlaser.ui.ProjectLabels
import com.example.boschlaser.ui.ProjectLoadState
import com.example.boschlaser.ui.ProjectScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class ProjectScreenInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @After fun finishScreen() { finishAndCloseScenario(compose.activityRule.scenario) }
    private val labels = ProjectLabels(
        emptyTitle = "Empty fixture title",
        emptyAll = "Empty fixture message",
        emptySketchTitle = "No sketches fixture",
        emptySketch = "Sketch empty fixture",
        emptyPhotoTitle = "No photos fixture",
        emptyPhoto = "Photo empty fixture",
        showAll = "Show all fixture",
        importAction = "Import fixture",
        loading = "Loading fixture",
        loadFailedTitle = "Load failed fixture",
        loadFailed = "Load failed message fixture",
        retry = "Retry fixture",
        preview = "Preview fixture",
        rename = "Rename",
        delete = "Delete",
        export = "Export",
        more = "More fixture",
        moreFor = "More actions for %1\$s",
        sketchBadge = "Sketch badge",
        photoBadge = "Photo badge",
    )

    @Test fun largeCatalogUsesVerticalLazyGridAndOpensScrolledProject() {
        val composed = mutableSetOf<String>()
        var opened: String? = null
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    (1..14).map { ProjectCardState("$it", "Project $it", "Time", hasSketch = true) },
                    labels, { opened = it }, {}, {}, {}, { composed += it.id },
                    modifier = Modifier.requiredSize(360.dp, 420.dp),
                )
            }
        }
        compose.onNodeWithText("Project 1").assertIsDisplayed()
        compose.waitForIdle()
        compose.runOnIdle { assertFalse("14" in composed) }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(13)
        compose.onNodeWithText("Project 14").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("14", opened) }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNodeWithText("Project 1").assertIsDisplayed()
    }

    @Test fun hundredItemCatalogComposesOnlyVisibleRangeAndOpensLastProject() {
        val composed = mutableSetOf<String>()
        var opened: String? = null
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    (1..100).map { ProjectCardState("id-$it", "Project $it", "Time", hasSketch = it % 2 == 0) },
                    labels, { opened = it }, {}, {}, {}, { composed += it.id },
                    modifier = Modifier.requiredSize(390.dp, 600.dp),
                )
            }
        }
        compose.onNodeWithText("Project 1").assertIsDisplayed()
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue("Only visible/prefetch cards compose, got ${composed.size}", composed.size < 100)
            assertFalse("id-100" in composed)
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(99)
        compose.onNodeWithText("Project 100").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals("id-100", opened)
            assertTrue("Even after scrolling, composition stays lazy", composed.size < 100)
        }
    }

    @Test fun gridAdaptsColumnsToNarrowAndWideConstraints() {
        val width = mutableStateOf(320f)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(width.value.dp, 900.dp)) {
                    ProjectScreen(
                        (1..5).map { ProjectCardState("p$it", "Project $it", "Time", hasSketch = true) },
                        labels, {}, {}, {}, {}, {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        fun top(id: String) = compose.onNodeWithTag("project-card-$id").fetchSemanticsNode().boundsInRoot.top
        fun left(id: String) = compose.onNodeWithTag("project-card-$id").fetchSemanticsNode().boundsInRoot.left
        compose.waitForIdle()
        assertTrue("320dp keeps one column", top("p2") > top("p1") + 1f)
        compose.runOnIdle { width.value = 840f }
        compose.waitForIdle()
        assertTrue("840dp places first two cards side by side", abs(top("p2") - top("p1")) < 1f)
        assertTrue(left("p2") > left("p1"))
        assertTrue(abs(top("p4") - top("p1")) < 1f)
        assertTrue("840dp wraps the fifth card", top("p5") > top("p1") + 1f)
        compose.runOnIdle { width.value = 390f }
        compose.waitForIdle()
        assertTrue("390dp places first two cards side by side", abs(top("p2") - top("p1")) < 1f)
        assertTrue("390dp wraps the third card", top("p3") > top("p1") + 1f)
    }

    @Test fun compactCardShowsContentBadgesAndMenuUsesStableIdentity() {
        val actions = mutableListOf<Pair<String, String>>()
        val thumbnails = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    listOf(
                        ProjectCardState("first", "First fixture", "Time", hasSketch = true,
                            photoAssetIds = listOf("photo-a", "photo-b")),
                        ProjectCardState("second", "Second fixture", "Time", photoAssetIds = listOf("photo-c")),
                    ),
                    labels,
                    onOpen = { actions += "open" to it },
                    onRename = { actions += "rename" to it },
                    onDelete = { actions += "delete" to it },
                    onExport = { actions += "export" to it },
                    thumbnail = { thumbnails += it.id },
                )
            }
        }
        compose.onNodeWithText(labels.sketchBadge).assertIsDisplayed()
        compose.onAllNodesWithText(labels.photoBadge).assertCountEquals(2)
        for (label in listOf("Rename", "Delete", "Export")) {
            val beforeMenu = actions.toList()
            compose.onNodeWithTag("project-menu-first").performClick()
            compose.runOnIdle {
                assertEquals("Opening the menu must not open the project", beforeMenu, actions)
            }
            compose.onNodeWithText(label).performClick()
            compose.onNodeWithText(label).assertDoesNotExist()
        }
        compose.onNodeWithTag("project-card-open-second").performClick()
        for (label in listOf("Rename", "Delete", "Export")) {
            val beforeMenu = actions.toList()
            compose.onNodeWithTag("project-menu-second").performClick()
            compose.runOnIdle {
                assertEquals("Opening the menu must not open a project", beforeMenu, actions)
            }
            compose.onNodeWithText(label).performClick()
            compose.onNodeWithText(label).assertDoesNotExist()
        }
        compose.runOnIdle {
            assertEquals(listOf(
                "rename" to "first", "delete" to "first", "export" to "first",
                "open" to "second", "rename" to "second", "delete" to "second", "export" to "second",
            ), actions)
            assertEquals(setOf("first", "second"), thumbnails.toSet())
        }
    }

    @Test fun sameNameProjectsKeepActionsBoundToProjectId() {
        var opened: String? = null
        val actions = mutableListOf<Pair<String, String>>()
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    listOf(
                        ProjectCardState("same-a", "Same fixture", "10:00", hasSketch = true),
                        ProjectCardState("same-b", "Same fixture", "11:00", hasSketch = true),
                    ),
                    labels,
                    onOpen = { opened = it },
                    onRename = { actions += "rename" to it },
                    onDelete = { actions += "delete" to it },
                    onExport = { actions += "export" to it },
                    thumbnail = {},
                )
            }
        }
        compose.onNodeWithTag("project-card-open-same-b").performClick()
        compose.onNodeWithTag("project-menu-same-a").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.runOnIdle {
            assertEquals("same-b", opened)
            assertEquals(listOf("delete" to "same-a"), actions)
        }
    }

    @Test fun emptyCatalogDisplaysLocalizedEmptyStateWithoutProjectActions() {
        compose.setContent {
            MaterialTheme { ProjectScreen(emptyList(), labels, {}, {}, {}, {}, {}) }
        }
        compose.onNodeWithText(labels.emptyTitle).assertIsDisplayed()
        compose.onNodeWithText(labels.emptyAll).assertIsDisplayed()
        compose.onNodeWithTag("project-empty-title").assertIsDisplayed()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    @Test fun emptyCatalogOffersVisibleImportAction() {
        var imports = 0
        compose.setContent {
            MaterialTheme {
                ProjectScreen(emptyList(), labels, {}, {}, {}, {}, {}, onImport = { imports++ })
            }
        }
        compose.onNodeWithText(labels.importAction).assertIsDisplayed()
        compose.onNodeWithTag("project-empty-action").performClick()
        compose.runOnIdle { assertEquals(1, imports) }
    }

    @Test fun filteredEmptyStateNamesMissingTypeAndOffersShowAll() {
        var changed: ProjectFilter? = null
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    emptyList(), labels, {}, {}, {}, {}, {},
                    filter = ProjectFilter.SKETCH, hasAnyProjects = true,
                    onFilterChange = { changed = it },
                )
            }
        }
        compose.onNodeWithText(labels.emptySketchTitle).assertIsDisplayed()
        compose.onNodeWithText(labels.emptySketch).assertIsDisplayed()
        compose.onNodeWithText(labels.emptyAll).assertDoesNotExist()
        compose.onNodeWithText(labels.showAll).assertIsDisplayed()
        compose.onNodeWithTag("project-empty-action").performClick()
        compose.runOnIdle { assertEquals(ProjectFilter.ALL, changed) }
    }

    @Test fun loadingStateDoesNotPretendTheLibraryIsEmpty() {
        compose.setContent {
            MaterialTheme { ProjectScreen(emptyList(), labels, {}, {}, {}, {}, {}, loadState = ProjectLoadState.LOADING) }
        }
        compose.onNodeWithTag("projects-loading").assertIsDisplayed()
        compose.onNodeWithText(labels.loading).assertIsDisplayed()
        compose.onNodeWithText(labels.emptyTitle).assertDoesNotExist()
    }

    @Test fun realVerticalSwipeReachesFourteenthProjectAndGridOnlyScrollsVertically() {
        val composed = mutableSetOf<String>()
        var opened: String? = null
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    (1..14).map { ProjectCardState("$it", "Project $it", "Time", hasSketch = true) },
                    labels, { opened = it }, {}, {}, {}, { composed += it.id },
                    modifier = Modifier.requiredSize(360.dp, 420.dp),
                )
            }
        }
        val grid = compose.onNodeWithTag("project-grid")
        val semantics = grid.fetchSemanticsNode().config
        assertNotNull("Main region must expose vertical scrolling",
            semantics.getOrNull(SemanticsProperties.VerticalScrollAxisRange))
        assertFalse("Main region must not expose a second horizontal scroll axis",
            semantics.contains(SemanticsProperties.HorizontalScrollAxisRange))
        compose.onNodeWithText("Project 1").assertIsDisplayed()
        compose.waitForIdle()
        compose.runOnIdle { assertFalse("14" in composed) }
        // Drive the real vertical gesture instead of performScrollToIndex.
        repeat(30) {
            if (compose.onAllNodesWithText("Project 14").fetchSemanticsNodes().isNotEmpty()) return@repeat
            grid.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Project 14").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("14", opened) }
        // Returning to the first project also works with the real downward gesture.
        repeat(30) {
            if (compose.onAllNodesWithText("Project 1").fetchSemanticsNodes().isNotEmpty()) return@repeat
            grid.performTouchInput { swipeDown() }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Project 1").assertIsDisplayed()
    }

    @Test fun thousandItemCatalogStaysLazyAndRequestsOnlyVisibleThumbnails() {
        val composed = mutableSetOf<String>()
        var opened: String? = null
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    (1..1000).map { ProjectCardState("id-$it", "Project $it", "Time", hasSketch = it % 2 == 0) },
                    labels, { opened = it }, {}, {}, {}, { composed += it.id },
                    modifier = Modifier.requiredSize(390.dp, 600.dp),
                )
            }
        }
        val grid = compose.onNodeWithTag("project-grid")
        compose.onNodeWithText("Project 1").assertIsDisplayed()
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue("Only visible cards compose, got ${composed.size}", composed.size < 60)
            assertFalse("id-1000" in composed)
        }
        repeat(3) {
            grid.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        compose.runOnIdle {
            assertTrue("Thumbnail requests stay bounded, got ${composed.size}", composed.size < 120)
            assertFalse("Composition is not a full catalog scan", composed.size >= 1000)
            assertFalse("id-1000" in composed)
        }
        grid.performScrollToIndex(999)
        compose.onNodeWithText("Project 1000").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals("id-1000", opened)
            assertTrue("Even after jumping, not every project composes/requests a thumbnail", composed.size < 1000)
        }
    }

    @Test fun failedInitialLoadOffersRetryWithoutPretendingTheLibraryIsEmpty() {
        var retries = 0
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    emptyList(), labels, {}, {}, {}, {}, {},
                    loadState = ProjectLoadState.FAILED,
                    onRetry = { retries++ },
                    onImport = {},
                )
            }
        }
        compose.onNodeWithText(labels.loadFailedTitle).assertIsDisplayed()
        compose.onNodeWithText(labels.loadFailed).assertIsDisplayed()
        compose.onNodeWithText(labels.emptyTitle).assertDoesNotExist()
        compose.onNodeWithTag("projects-loading").assertDoesNotExist()
        compose.onNodeWithText(labels.retry).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun filterSwitchReturnsToTopWhileSameFilterRecompositionKeepsPosition() {
        val filter = mutableStateOf(ProjectFilter.ALL)
        val page = mutableStateOf(1)
        val all = (1..14).map { ProjectCardState("$it", "Project $it", "Time", hasSketch = true) }
        lateinit var gridState: LazyGridState
        compose.setContent {
            MaterialTheme {
                gridState = rememberLazyGridState()
                val cards = remember(filter.value, page.value) {
                    when (filter.value) {
                        ProjectFilter.ALL -> all
                        ProjectFilter.SKETCH -> all.filter { card -> (card.id.toIntOrNull() ?: 0) <= 9 }
                        ProjectFilter.PHOTO -> emptyList()
                    }
                }
                ProjectScreen(
                    cards, labels, {}, {}, {}, {}, {},
                    modifier = Modifier.requiredSize(360.dp, 420.dp),
                    filter = filter.value,
                    hasAnyProjects = true,
                    onFilterChange = { filter.value = it },
                    gridState = gridState,
                )
            }
        }
        compose.onNodeWithTag("project-grid").performScrollToIndex(10)
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(gridState.firstVisibleItemIndex > 0) }
        val indexBefore = gridState.firstVisibleItemIndex
        // Same-filter data refresh (for example a reading arrival) must not jump to the top.
        compose.runOnIdle { page.value = 2 }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(indexBefore, gridState.firstVisibleItemIndex) }

        // Changing the filter resets the grid to its first row.
        compose.runOnIdle { filter.value = ProjectFilter.SKETCH }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, gridState.firstVisibleItemIndex) }

        // Returning to ALL also starts at the top even though the grid state was scrolled earlier.
        compose.onNodeWithTag("project-grid").performScrollToIndex(5)
        compose.waitForIdle()
        compose.runOnIdle { filter.value = ProjectFilter.ALL }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(0, gridState.firstVisibleItemIndex) }
    }

    @Test fun hoistedGridStateRestoresAfterHostScreenReturns() {
        val showGrid = mutableStateOf(true)
        lateinit var gridState: LazyGridState
        compose.setContent {
            MaterialTheme {
                gridState = rememberLazyGridState()
                if (showGrid.value) {
                    ProjectScreen(
                        (1..14).map { ProjectCardState("$it", "Project $it", "Time", hasSketch = true) },
                        labels, {}, {}, {}, {}, {},
                        modifier = Modifier.requiredSize(360.dp, 420.dp),
                        gridState = gridState,
                    )
                } else {
                    Box(Modifier.requiredSize(360.dp, 420.dp))
                }
            }
        }
        compose.onNodeWithTag("project-grid").performScrollToIndex(8)
        compose.waitForIdle()
        val indexBefore = gridState.firstVisibleItemIndex
        assertTrue(indexBefore > 0)
        compose.runOnIdle { showGrid.value = false }
        compose.waitForIdle()
        compose.onNodeWithTag("project-grid").assertDoesNotExist()
        compose.runOnIdle { showGrid.value = true }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(indexBefore, gridState.firstVisibleItemIndex)
            assertTrue("Project 9/10 row should still be near the viewport", "9" in gridState.layoutInfo.visibleItemsInfo.map { it.key })
        }
    }

    @Test fun cardUsesSingleOpenTargetWithDecorativeThumbnailAndNonInteractiveBadges() {
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    listOf(ProjectCardState("same", "Named fixture", "10:00", hasSketch = true,
                        photoAssetIds = listOf("photo-a"))),
                    labels, { actions += "open:$it" }, { actions += "rename:$it" }, { actions += "delete:$it" },
                    { actions += "export:$it" }, {},
                )
            }
        }
        val card = compose.onNodeWithTag("project-card-open-same").fetchSemanticsNode()
        val cardTexts = card.config[SemanticsProperties.Text].map { it.text }
        assertEquals(1, cardTexts.count { it == "Named fixture" })
        assertTrue("Sketch badge lives on the card node", labels.sketchBadge in cardTexts)
        assertTrue("Photo badge lives on the card node", labels.photoBadge in cardTexts)
        val thumbnail = compose.onNodeWithTag("project-thumbnail-same", useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("Decorative thumbnail must not repeat an accessible name",
            thumbnail.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty())
        // Badges are not clickable controls: the only clickable nodes are the card and its menu.
        val clickable = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals(2, clickable.size)
        val menu = compose.onNodeWithTag("project-menu-same").fetchSemanticsNode()
        assertEquals(listOf("More actions for Named fixture"),
            menu.config[SemanticsProperties.ContentDescription])
        assertTrue("Menu touch target must be at least 48dp", menu.size.height >= 47f && menu.size.width >= 47f)
        compose.onNodeWithTag("project-menu-same").performClick()
        compose.runOnIdle { assertTrue("Opening the menu must not open the card", actions.isEmpty()) }
        compose.onNodeWithText("Delete").performClick()
        compose.runOnIdle { assertEquals(listOf("delete:same"), actions) }
    }

    @Test fun sameNameSecondProjectDeleteAndCancelStayBoundToItsId() {
        val cards = mutableStateOf(listOf(
            ProjectCardState("same-a", "Same fixture", "10:00", hasSketch = true),
            ProjectCardState("same-b", "Same fixture", "11:00", hasSketch = true),
        ))
        var opened: String? = null
        var pendingDelete: String? = null
        compose.setContent {
            MaterialTheme {
                ProjectScreen(
                    cards.value, labels, { opened = it }, {}, { pendingDelete = it }, {}, {},
                )
            }
        }
        compose.onNodeWithTag("project-menu-same-b").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.runOnIdle {
            assertEquals("same-b", pendingDelete)
            assertNull("Choosing Delete must not open the project", opened)
            assertEquals(2, cards.value.size)
        }
        // Cancel keeps both same-name projects untouched.
        compose.runOnIdle { pendingDelete = null }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(listOf("same-a", "same-b"), cards.value.map { it.id })
            // Confirming removes only the second project; the remaining first still opens by ID.
            cards.value = cards.value.filter { it.id != "same-b" }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("project-menu-same-a").assertExists()
        compose.onNodeWithTag("project-menu-same-b").assertDoesNotExist()
        compose.onNodeWithTag("project-card-open-same-a").performClick()
        compose.runOnIdle { assertEquals("same-a", opened) }
    }

    @Test fun removingLastProjectTransitionsToEmptyStateAndKeepsNoStaleCard() {
        val cards = mutableStateOf(listOf(
            ProjectCardState("only", "Only project fixture", "10:00", hasSketch = true,
                photoAssetIds = listOf("photo-only")),
        ))
        var deleted: String? = null
        compose.setContent {
            MaterialTheme {
                ProjectScreen(cards.value, labels, {}, {}, { deleted = it }, {}, {})
            }
        }
        compose.onNodeWithText(labels.sketchBadge).assertIsDisplayed()
        compose.onNodeWithText(labels.photoBadge).assertIsDisplayed()
        compose.onNodeWithTag("project-menu-only").performClick()
        compose.onNodeWithText(labels.delete).performClick()
        compose.runOnIdle {
            assertEquals("only", deleted)
            cards.value = emptyList()
        }
        compose.waitForIdle()
        compose.onNodeWithText(labels.emptyTitle).assertIsDisplayed()
        compose.onNodeWithTag("project-card-only").assertDoesNotExist()
        compose.onNodeWithTag("project-menu-only").assertDoesNotExist()
    }

    @Test fun androidHostObservesRenameAndDeletionFromApplicationCatalog() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val services = ProjectServices.get(context)
        val fixtureName = "Live catalog ${java.util.UUID.randomUUID()}"
        val project = kotlinx.coroutines.runBlocking { services.createSketch(fixtureName).await() }
        try {
            compose.setContent {
                MaterialTheme {
                    com.example.boschlaser.ui.AndroidProjectList(services,
                        com.example.boschlaser.ui.ProjectFilter.SKETCH, labels, { "Time" }, {}, {}, {}, {})
                }
            }
            compose.onNodeWithText(fixtureName).assertIsDisplayed()
            kotlinx.coroutines.runBlocking { services.rename(project.manifest.projectId, "Renamed $fixtureName").await() }
            compose.onNodeWithText("Renamed $fixtureName").assertIsDisplayed()
            compose.onNodeWithText(fixtureName).assertDoesNotExist()
            kotlinx.coroutines.runBlocking { services.delete(project.manifest.projectId).await() }
            compose.onNodeWithText("Renamed $fixtureName").assertDoesNotExist()
        } finally { kotlinx.coroutines.runBlocking { services.delete(project.manifest.projectId).await() } }
    }
}
