package de.jbecker.tractivewatch

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import de.jbecker.tractivewatch.data.ChannelEvent
import de.jbecker.tractivewatch.data.CredentialsStore
import de.jbecker.tractivewatch.data.TrackerUi
import de.jbecker.tractivewatch.data.TractiveApiError
import de.jbecker.tractivewatch.data.TractiveClient
import de.jbecker.tractivewatch.ui.PetScreen
import de.jbecker.tractivewatch.ui.TractiveWatchTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Licht/Ton/Live: vom Tippen über die Tractive-API bis zur Anzeige. */
@RunWith(AndroidJUnit4::class)
class TrackerCommandTest {

    /** Antwortet wie der echte Server: Befehle gibt es nur per GET, sonst 404 als Klartext. */
    private class FakeTractive : Interceptor {
        val requests = CopyOnWriteArrayList<String>()

        // Echte Antwort auf ".../on": angenommen, aber noch nicht ausgeführt
        var commandAnswer = 200 to
            """{"active":false,"started_at":null,"timeout":300,"remaining":0,"pending":true,"reconnecting":false}"""

        // Hält die Antwort auf die Zonen-Abfrage zurück, bis der Test sie freigibt
        var zoneGate = CountDownLatch(0)

        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            val call = "${request.method} ${request.url.encodedPath}"
            requests += call
            val (code, body) = when (call) {
                "POST /4/auth/token" ->
                    200 to """{"user_id":"u1","access_token":"neu","expires_at":4102444800}"""
                "GET /4/user/u1/trackable_objects" -> 200 to """[{"_id":"p1"}]"""
                "GET /4/trackable_object/p1" ->
                    200 to """{"_id":"p1","device_id":"T1","details":{"name":"Bello"}}"""
                "GET /4/tracker/T1" -> {
                    zoneGate.await(5, TimeUnit.SECONDS)
                    200 to """{"_id":"T1","state":"OPERATIONAL","state_reason":"POWER_SAVING"}"""
                }
                else ->
                    if (call.startsWith("GET /4/tracker/T1/command/")) commandAnswer else 404 to "Not Found"
            }
            return Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(code).message("").body(body.toResponseBody()).build()
        }
    }

    @get:Rule
    val rule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val server = FakeTractive()
    private val repo = newRepo()

    private fun newRepo() =
        Repo(context, TractiveClient(context, OkHttpClient.Builder().addInterceptor(server).build()))

    /** Die Zone wird nach der Haustier-Liste im Hintergrund abgefragt. */
    private fun waitForPowerSaving() = rule.waitUntil(5_000) {
        rule.waitForIdle()
        TrackerUi.powerSaving["T1"] != null
    }

    private fun receive(event: String) {
        val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        repo.applyEvent(moshi.adapter(ChannelEvent::class.java).fromJson(event)!!)
    }

    @Before
    fun login() {
        TrackerUi.reset()
        runBlocking { repo.client.login("a@b.example", "pw") }
    }

    @After
    fun logout() = repo.logout()

    @Test
    fun commandsAreSentAsGet() {
        runBlocking {
            repo.toggle("T1", "led")
            repo.toggle("T1", "led")
            repo.toggle("T1", "buzzer")
            repo.toggle("T1", "live")
        }
        assertEquals(
            listOf(
                "GET /4/tracker/T1/command/led_control/on",
                "GET /4/tracker/T1/command/led_control/off",
                "GET /4/tracker/T1/command/buzzer_control/on",
                "GET /4/tracker/T1/command/live_tracking/on",
            ),
            server.requests.filter { "/command/" in it },
        )
    }

    @Test
    fun commandIsPendingUntilTrackerConfirms() {
        runBlocking { repo.toggle("T1", "led") }
        assertEquals(true, TrackerUi.led["T1"])
        assertEquals(true, TrackerUi.pending["T1" to "led"])

        // Noch unbestätigt: Tractive meldet den alten Zustand
        receive("""{"tracker_id":"T1","led_control":{"active":false,"remaining":0,"pending":true}}""")
        assertEquals(true, TrackerUi.led["T1"])
        assertEquals(true, TrackerUi.pending["T1" to "led"])

        receive("""{"tracker_id":"T1","led_control":{"active":true,"remaining":298,"pending":false}}""")
        assertEquals(true, TrackerUi.led["T1"])
        assertNull(TrackerUi.pending["T1" to "led"])
    }

    @Test
    fun unconfirmedCommandFallsBackToRealState() {
        runBlocking { repo.toggle("T1", "led") }
        receive("""{"tracker_id":"T1","led_control":{"active":false,"remaining":0,"pending":false}}""")
        assertEquals(false, TrackerUi.led["T1"])
        assertNull(TrackerUi.pending["T1" to "led"])
    }

    @Test
    fun rejectedCommandChangesNothing() {
        server.commandAnswer = 404 to "Not Found"
        val e = assertThrows(TractiveApiError::class.java) { runBlocking { repo.toggle("T1", "led") } }
        assertEquals(404, e.code)
        assertNull(TrackerUi.led["T1"])
        assertNull(TrackerUi.pending["T1" to "led"])
    }

    @Test
    fun noTimeLeftMeansOffForLightButNotForLiveTracking() {
        receive(
            """{"tracker_id":"T1","led_control":{"active":true,"remaining":0,"pending":false},
               "live_tracking":{"active":true,"remaining":0,"pending":false}}""",
        )
        assertEquals(false, TrackerUi.led["T1"])
        assertEquals(true, TrackerUi.live["T1"])
    }

    @Test
    fun powerSavingZoneIsKnownFromLoadingAndFromChannel() {
        runBlocking { repo.loadPets() }
        waitForPowerSaving()
        assertEquals(true, TrackerUi.powerSaving["T1"])

        // Reines Positions-Event sagt nichts über die Zone
        receive("""{"tracker_id":"T1","position":{"latlong":[1.0,2.0]}}""")
        assertEquals(true, TrackerUi.powerSaving["T1"])

        receive("""{"tracker_id":"T1","tracker_state":"OPERATIONAL","tracker_state_reason":null}""")
        assertEquals(false, TrackerUi.powerSaving["T1"])

        receive("""{"tracker_id":"T1","tracker_state":"OPERATIONAL","tracker_state_reason":"POWER_SAVING"}""")
        assertEquals(true, TrackerUi.powerSaving["T1"])
    }

    @Test
    fun powerSavingZoneIsLoadedEvenIfHomeScreenIsLeftAtOnce() {
        server.zoneGate = CountDownLatch(1)
        val homeScreen = CoroutineScope(Dispatchers.Default)
        homeScreen.launch { repo.loadPets() }
        rule.waitUntil(5_000) {
            rule.waitForIdle()
            "GET /4/tracker/T1" in server.requests
        }
        homeScreen.cancel()
        server.zoneGate.countDown()
        waitForPowerSaving()
        assertEquals(true, TrackerUi.powerSaving["T1"])
    }

    @Test
    fun petsLoadAfterStartWithExpiredSession() {
        CredentialsStore(context).setSession("u1", "alt", System.currentTimeMillis() - 1_000)
        runBlocking { newRepo().loadPets() }
        assertNull(TrackerUi.loadError.value)
        assertEquals(listOf("T1"), TrackerUi.pets.map { it.trackerId })
    }

    @Test
    fun petScreenSaysThatLightIsNotConfirmedAndWhy() {
        runBlocking { repo.loadPets() }
        rule.setContent { TractiveWatchTheme { PetScreen(repo, 0, onOpenMap = {}, onFinished = {}) } }

        waitForPowerSaving()
        rule.onNodeWithText("Energiesparzone", substring = true).assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Licht (LED)"))
        rule.onNodeWithText("Licht (LED)").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("wartet auf Tracker…", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
    }
}
