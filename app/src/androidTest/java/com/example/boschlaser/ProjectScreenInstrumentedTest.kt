package com.example.boschlaser

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.boschlaser.ui.ProjectCardState
import com.example.boschlaser.ui.ProjectFilter
import com.example.boschlaser.ui.ProjectLabels
import com.example.boschlaser.ui.ProjectScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            MaterialTheme { ProjectScreen(emptyList(), labels, {}, {}, {}, {}, {}, loading = true) }
        }
        compose.onNodeWithTag("projects-loading").assertIsDisplayed()
        compose.onNodeWithText(labels.loading).assertIsDisplayed()
        compose.onNodeWithText(labels.emptyTitle).assertDoesNotExist()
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
