package dk.langkilde.mindwheel.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import dk.langkilde.mindwheel.MindWheelApp
import dk.langkilde.mindwheel.remote.ConnectionState
import dk.langkilde.mindwheel.remote.HelloInfo
import dk.langkilde.mindwheel.remote.objects
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Going back to a screen shows what it loaded last at once, while it loads again; nothing blanks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = MindWheelApp::class)
class LoadOnBackUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var app: MindWheelApp
    private val asked = mutableListOf<String>()
    private var answered = 0

    /** A Mac that answers every request after [MAC_MS], the nth answer saying n. */
    @Before
    fun connect() {
        app = ApplicationProvider.getApplicationContext()
        val field = app.connection.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(app.connection) as MutableStateFlow<ConnectionState>).value =
            ConnectionState.Connected("Mac", "host", HelloInfo("Mac", 1, "Claude", null, emptyList(), emptyList()))
        app.connection.rpc.sender = { text ->
            val o = Json.parseToJsonElement(text).jsonObject
            val id = o["id"]!!.jsonPrimitive.content
            asked += o["method"]!!.jsonPrimitive.content
            Handler(Looper.getMainLooper()).postDelayed({
                answered++
                app.connection.rpc.onText("""{"id":"$id","result":{"items":[{"n":$answered}]}}""")
            }, MAC_MS)
            true
        }
    }

    private fun show(navigator: Navigator) {
        rule.setContent {
            ProvideApp(app) {
                MindWheelTheme {
                    MindWheelNavDisplay(navigator, navigator.state.mode, false) { _, screen ->
                        if (screen is Screen.Home) TwoLoads() else Text("screen " + screen.title())
                    }
                }
            }
        }
    }

    /** Two loads of different kinds in one composable, with the same keys. */
    @androidx.compose.runtime.Composable
    private fun TwoLoads() {
        val (count, _) = rememberLoad("same") { app.call("first").objects("items").size }
        val (names, _) = rememberLoad("same") { app.call("second").objects("items").map { it.toString() } }
        Column {
            LoadStatus(count, {})
            count.value?.let { Text("count $it") }
            names.value?.let { Text("names ${it.joinToString()}") }
        }
    }

    private fun idle(ms: Long) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
        rule.waitForIdle()
    }

    private fun skeletons() = rule.onAllNodes(hasContentDescription("Loading")).fetchSemanticsNodes().size

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun loadsInOneComposableKeepTheirOwnValuesAndShowAtOnceOnBack() {
        val navigator = Navigator(NavState.initial(Mode.PLAN))
        show(navigator)
        idle(MAC_MS + 100)
        rule.onNodeWithText("count 1").assertExists()
        rule.onNodeWithText("names {\"n\":2}").assertExists()

        rule.runOnUiThread { navigator.go(Screen.Tags) }
        rule.waitForIdle()
        asked.clear()
        back()

        assertEquals(0, skeletons())
        rule.onNodeWithText("count 1").assertExists()
        rule.onNodeWithText("names {\"n\":2}").assertExists()
        assertEquals(listOf("first", "second"), asked)
    }

    @Test
    fun backBeforeALoadFinishedJoinsItInsteadOfStartingOver() {
        val navigator = Navigator(NavState.initial(Mode.PLAN))
        show(navigator)
        idle(MAC_MS / 4)
        rule.runOnUiThread { navigator.go(Screen.Tags) }
        rule.waitForIdle()
        idle(MAC_MS / 4)
        asked.clear()
        back()

        assertEquals(emptyList<String>(), asked)
        idle(MAC_MS)
        rule.onNodeWithText("count 1").assertExists()
        assertEquals(0, skeletons())
    }

    private companion object {
        const val MAC_MS = 4_000L
    }
}
