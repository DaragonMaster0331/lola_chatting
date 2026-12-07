package com.lolaspeak.tutor

import android.os.Looper
import android.view.View
import android.widget.EditText
import androidx.navigation.findNavController
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import com.lolaspeak.tutor.ui.MainActivity
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Drives the real activity (Hilt, Room on disk, DataStore, engine with lexical fallback) through
 * onboarding, a conversation turn and every screen. Catches wiring, inflation and navigation
 * crashes that unit tests cannot see.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = HiltTestApplication::class, qualifiers = "w411dp-h891dp-xxhdpi")
class UiSmokeTest {
    @get:Rule val hilt = HiltAndroidRule(this)

    init {
        // The Android libengine.so cannot load on the JVM; run the engine through the same JSON protocol.
        com.lolaspeak.tutor.data.engine.EngineProvider.backendFactory = ::HostEngineBackend
    }

    private fun waitUntil(what: String, timeoutMs: Long = 60_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            // Advance the paused main looper by a frame so layout/draw callbacks run too.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(17))
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(30)
        }
        fail("Timed out waiting for: $what")
    }

    @Test fun onboardingConversationAndAllScreens() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var activity: MainActivity
            scenario.onActivity { activity = it }
            val nav = activity.findNavController(R.id.nav_host)
            fun dest() = nav.currentDestination?.id
            fun view(id: Int): View? = activity.findViewById(id)

            // 1. First launch redirects to onboarding.
            waitUntil("welcome screen") { dest() == R.id.welcomeFragment }
            activity.findViewById<EditText>(R.id.name_input).setText("Linh")
            view(R.id.start_button)!!.performClick()
            waitUntil("level screen") { dest() == R.id.levelFragment }

            // 2. Pick B1 and continue.
            val levels = activity.findViewById<RecyclerView>(R.id.level_list)
            waitUntil("level list") { levels.childCount >= 3 }
            levels.getChildAt(2).findViewById<View>(R.id.card).performClick()
            waitUntil("continue enabled") { view(R.id.continue_button)!!.isEnabled }
            view(R.id.continue_button)!!.performClick()
            waitUntil("topics screen") { dest() == R.id.topicsFragment }

            // 3. Topics are seeded; select one and start a conversation.
            val topics = activity.findViewById<RecyclerView>(R.id.topic_list)
            waitUntil("topics loaded", 120_000) { topics.childCount > 5 }
            topics.getChildAt(0).findViewById<View>(R.id.card).performClick()
            view(R.id.start_button)!!.performClick()
            waitUntil("conversation screen", 120_000) { dest() == R.id.conversationFragment }
            waitUntil("engine ready", 120_000) { view(R.id.loading)?.visibility == View.GONE }
            val messages = activity.findViewById<RecyclerView>(R.id.message_list)
            waitUntil("opening message") { (messages.adapter?.itemCount ?: 0) >= 1 }

            // 4. Send a message with a grammar error; Lola answers and a correction is attached.
            activity.findViewById<EditText>(R.id.input).setText("I listen music every day.")
            view(R.id.send_button)!!.performClick()
            waitUntil("reply", 60_000) { (messages.adapter?.itemCount ?: 0) >= 3 }
            waitUntil("correction card") {
                (0 until messages.childCount).any { messages.getChildAt(it).findViewById<View>(R.id.correction)?.visibility == View.VISIBLE }
            }

            // 5. Every other screen inflates and renders.
            for (destination in listOf(R.id.vocabularyFragment, R.id.grammarFragment, R.id.progressFragment, R.id.historyFragment, R.id.settingsFragment)) {
                scenario.onActivity { nav.navigate(destination) }
                waitUntil("screen $destination") { dest() == destination }
                shadowOf(Looper.getMainLooper()).idle()
            }
            // Words learned in the conversation appear; history lists the conversation.
            scenario.onActivity { nav.navigate(R.id.historyFragment) }
            waitUntil("history list") { (activity.findViewById<RecyclerView>(R.id.list)?.adapter?.itemCount ?: 0) >= 1 }
            scenario.onActivity { nav.navigate(R.id.grammarFragment) }
            waitUntil("grammar rules") { (activity.findViewById<RecyclerView>(R.id.list)?.adapter?.itemCount ?: 0) > 30 }

            // 6. Reopening the app resumes onboarding-free on the topics screen.
            scenario.recreate()
            scenario.onActivity { activity = it }
            waitUntil("after recreate") { activity.findNavController(R.id.nav_host).currentDestination != null }
            assertTrue(activity.findNavController(R.id.nav_host).currentDestination?.id != R.id.welcomeFragment)
        }
    }
}
