package com.green.music.ui

import android.graphics.Bitmap
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicMenuGlassTest {
    private val activity = Robolectric.buildActivity(ComponentActivity::class.java)
    @get:Rule val compose = AndroidComposeTestRule(TestRule { test, _ -> test }) { activity.get() }
    @After fun cleanup() { activity.pause().stop().destroy() }

    private fun checkWindow(label: String) {
        val row = compose.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val bounds = row.boundsInRoot
        val window = (row.root as ViewRootForTest).view
        assertNotSame(compose.activity.window.decorView, window.rootView)
        val node = android.graphics.RenderNode("music-menu").apply { setPosition(0, 0, window.width, window.height) }
        compose.runOnUiThread { window.draw(node.beginRecording()); node.endRecording() }
        val hardware = android.graphics.HardwareRenderer::class.java.getDeclaredMethod(
            "createHardwareBitmap", android.graphics.RenderNode::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
        ).invoke(null, node, window.width, window.height) as Bitmap
        val image = hardware.copy(Bitmap.Config.ARGB_8888, false)
        hardware.recycle()
        node.discardDisplayList()
        try {
            assertTrue("Menu must be at bottom: $bounds", bounds.center.y > image.height / 2)
            val scrim = image.getPixel(image.width / 2, image.height / 4)
            assertTrue("Glass leaked above the sheet", Color.alpha(scrim) < 180)
            var count = 0
            for (y in bounds.top.toInt() until bounds.bottom.toInt()) {
                for (x in bounds.left.toInt() until bounds.right.toInt()) {
                    val pixel = image.getPixel(x, y)
                    if (Color.alpha(pixel) > 200 && Color.green(pixel) > 145) count++
                }
            }
            assertTrue("Menu text clipped in its own window: $count", count > 25)
        } finally { image.recycle() }
    }

    @Test fun sheetPaintsRowsAndReleasesCaptureAcrossStyleChanges() {
        activity.setup()
        var visible by mutableStateOf(false)
        var clear by mutableStateOf(true)
        var enabled by mutableStateOf(true)
        var taps = 0
        val host = MusicMenuHost()
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CompositionLocalProvider(LocalMusicMenuHost provides host) {
                    Box(Modifier.fillMaxSize().then(host.capture).background(androidx.compose.ui.graphics.Color(0xFF18365C))) {
                        if (visible) MusicBottomSheet(
                            onDismissRequest = { visible = false },
                            solid = MaterialTheme.colorScheme.surfaceContainerLow,
                            translucent = clear.takeIf { enabled },
                        ) {
                            Text("Song actions", Modifier.fillMaxWidth().clickable { taps++; visible = false }.padding(16.dp))
                            Text("Playlist actions", Modifier.fillMaxWidth().padding(16.dp))
                        }
                    }
                }
            }
        }
        for (style in listOf(1, 2, 0)) {
            compose.runOnIdle { enabled = style != 0; clear = style == 1; visible = true }
            checkWindow("Song actions")
            compose.runOnIdle {
                assertEquals(enabled, host.layer != null)
                if (enabled) assertTrue(host.coordinates?.isAttached == true)
            }
            if (style == 1) {
                compose.onNode(isDialog()).performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height / 4f)) }
                compose.onNode(isDialog()).assertDoesNotExist()
                compose.runOnIdle { visible = true }
                checkWindow("Playlist actions")
            }
            compose.onNodeWithText("Song actions").performTouchInput { click() }
            compose.onNodeWithText("Song actions").assertDoesNotExist()
            compose.runOnIdle {
                assertNull(host.layer)
                assertNull(host.coordinates)
            }
        }
        assertEquals(3, taps)
    }
}
