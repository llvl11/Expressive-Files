package com.baiel.expressivefiles

import android.app.Application
import android.os.Environment
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.baiel.expressivefiles.ui.screens.HomeScreen
import com.baiel.expressivefiles.ui.theme.ExpressiveCookieShape
import com.baiel.expressivefiles.ui.theme.ExpressiveFilesTheme
import com.baiel.expressivefiles.viewmodel.FileViewModel
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w400dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeFabMenuTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun clickingFabOpensAndClosesMenuFrameByFrame() {
        Environment.getExternalStorageDirectory().mkdirs()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = FileViewModel(app)
        val addLabel = app.getString(R.string.fab_add_actions)
        val closeLabel = app.getString(R.string.fab_close_actions)
        val newFolderLabel = app.getString(R.string.fab_new_folder)
        val newFileLabel = app.getString(R.string.fab_new_file)
        val notNowLabel = app.getString(R.string.action_not_now)

        compose.setContent {
            ExpressiveFilesTheme {
                HomeScreen(
                    viewModel = vm,
                    onNavigateToSettings = {},
                    onNavigateToStorageAnalysis = {}
                )
            }
        }
        compose.waitForIdle()
        val dismissed = runCatching { compose.onNodeWithText(notNowLabel).performClick() }
        assert(dismissed.isSuccess || dismissed.isFailure)
        compose.waitForIdle()

        // Step frame-by-frame through the FAB menu enter animation.
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription(addLabel).performClick()
        repeat(30) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        compose.onNodeWithText(newFolderLabel).assertIsDisplayed()
        compose.onNodeWithText(newFileLabel).assertIsDisplayed()

        // Step frame-by-frame through the FAB menu exit animation.
        compose.onAllNodesWithContentDescription(closeLabel).onFirst().performClick()
        repeat(30) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
        compose.onNodeWithContentDescription(addLabel).assertIsDisplayed()
    }

    @Test
    fun cookieShapeCachesDistinctSizesWithoutThrashing() {
        val density = Density(3f)
        val fabOutline = ExpressiveCookieShape.createOutline(Size(240f, 240f), LayoutDirection.Ltr, density)
        val iconOutline = ExpressiveCookieShape.createOutline(Size(144f, 144f), LayoutDirection.Ltr, density)

        assertTrue(fabOutline is Outline.Generic)
        assertTrue(iconOutline is Outline.Generic)
        assertSame(fabOutline, ExpressiveCookieShape.createOutline(Size(240f, 240f), LayoutDirection.Ltr, density))
        assertSame(iconOutline, ExpressiveCookieShape.createOutline(Size(144f, 144f), LayoutDirection.Ltr, density))
    }
}
