package cn.izis.izisbridge

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.matcher.ViewMatchers.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.hamcrest.Matchers.containsString

@RunWith(AndroidJUnit4::class)
class TrainingDeviceTest {
    private fun label(id: Int) = androidx.core.content.ContextCompat.getContextForLanguage(
        InstrumentationRegistry.getInstrumentation().targetContext
    ).getString(id).substringBefore("%").trim()

    @Test fun smallScreenSetup() {
        org.junit.Assume.assumeTrue(android.os.Build.HARDWARE in listOf("ranchu", "goldfish") &&
            InstrumentationRegistry.getArguments().getString("screens") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val old = prefs.getBoolean("lightMode", false)
        val previous = AppCompatDelegate.getApplicationLocales()
        try {
            for (language in listOf("en", "zh-Hans")) for (theme in listOf("dark", "light")) {
                prefs.edit().putBoolean("lightMode", theme == "light").commit()
                fun capture(name: String) {
                    onView(isRoot()).check { view, error ->
                        if (error != null) throw error
                        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                        view.draw(android.graphics.Canvas(bitmap))
                        context.openFileOutput("$language-$theme-$name.png", 0).use {
                            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                        }
                        bitmap.recycle()
                    }
                }
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language)) }
                    scenario.onActivity { assertEquals(if (language == "en") "New Game" else "开始对弈", it.getString(R.string.new_game)) }
                    onView(withText(R.string.new_game)).check(matches(isDisplayed()))
                    capture("home")
                    onView(withText(R.string.new_game)).perform(click())
                    onView(withText(R.string.local_computer)).perform(scrollTo(), click())
                    onView(withText("KaTrain")).perform(scrollTo(), click())
                    capture("setup")
                    onView(withText(containsString(label(R.string.playing_style)))).perform(scrollTo(), click())
                    capture("styles")
                    pressBack()
                    onView(withText(containsString(label(R.string.game_options)))).perform(scrollTo(), click())
                    onView(withText(containsString(label(R.string.analysis_depth)))).perform(scrollTo())
                    capture("options")
                    pressBack()
                    onView(withText(R.string.settings)).perform(scrollTo(), click())
                    capture("settings")
                    onView(withText(R.string.connections)).perform(scrollTo(), click())
                    capture("connections")
                    scenario.onActivity { it.go("Library") }
                    capture("library")
                    scenario.onActivity { it.go("Study") }
                    capture("study")
                    scenario.onActivity { AppCompatDelegate.setApplicationLocales(previous) }
                }
            }
        } finally {
            prefs.edit().putBoolean("lightMode", old).commit()
        }
    }

    @Test fun savedRead19ProfileRestartsWithoutConnecting() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        context.stopService(Intent(context, TrainingService::class.java))
        instrumentation.waitForIdleSync()
        val ui = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val credentials = context.getSharedPreferences("credentials", Context.MODE_PRIVATE)
        val oldKey = credentials.getString("cloud", null)
        val oldProfile = ui.getString("profile", null)
        val oldSuccess = ui.getString("successfulProfile", null)
        val synthetic = "kg_live_" + java.util.UUID.randomUUID().toString().replace("-", "")
        try {
            Credentials(context).put("cloud", synthetic)
            ui.edit().putString("profile", "cloud").putString("successfulProfile", "desktop").commit()
            repeat(2) {
                var service: TrainingService? = null
                val connection = object : android.content.ServiceConnection {
                    override fun onServiceConnected(n: android.content.ComponentName, b: android.os.IBinder) { service = (b as TrainingService.LocalBinder).service }
                    override fun onServiceDisconnected(n: android.content.ComponentName) { service = null }
                }
                context.bindService(Intent(context, TrainingService::class.java), connection, Context.BIND_AUTO_CREATE)
                val end = android.os.SystemClock.elapsedRealtime() + 10000
                while (service == null && android.os.SystemClock.elapsedRealtime() < end) Thread.sleep(50)
                assertNotNull(service)
                assertEquals("cloud", service!!.profile)
                assertTrue(service!!.cloud.status.configured)
                assertFalse(service!!.cloud.connected); assertFalse(service!!.hardware.active); assertNull(service!!.game)
                val replacement = mapOf("credential" to "kg_live_" + java.util.UUID.randomUUID())
                assertThrows(IllegalArgumentException::class.java) {
                    service!!.configureFromPhone("cloud", replacement)
                }
                assertThrows(IllegalArgumentException::class.java) {
                    service!!.configureFromPhone("cloud", replacement + mapOf("computer" to "0".repeat(64), "replace" to "yes"))
                }
                assertEquals(synthetic, Credentials(context).get("cloud"))
                assertFalse(credentials.getString("cloud", "")!!.contains(synthetic))
                context.unbindService(connection)
                context.stopService(Intent(context, TrainingService::class.java))
                instrumentation.waitForIdleSync()
            }
        } finally {
            credentials.edit().putString("cloud", oldKey).commit()
            ui.edit().putString("profile", oldProfile).putString("successfulProfile", oldSuccess).commit()
        }
    }
    @Test fun homeAndProviderDependentSetup() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withText(R.string.new_game)).perform(scrollTo(), click())
            onView(withText(R.string.local_computer)).perform(scrollTo(), click())
            onView(withText("KaTrain")).perform(scrollTo(), click())
            onView(withText(R.string.approximate_rank)).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText(containsString(label(R.string.playing_style)))).perform(scrollTo(), click())
            onView(withText(containsString(label(R.string.historical_pro)))).perform(click())
            onView(withText(containsString(label(R.string.professional_games)))).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText(R.string.approximate_rank)).check(doesNotExist())
            onView(withText(R.string.teaching)).perform(scrollTo(), click())
            onView(withText(containsString(label(R.string.mistake_threshold_points)))).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withText("Read19")).perform(scrollTo(), click())
            onView(withText(containsString(label(R.string.playing_style)))).check(doesNotExist())
            onView(withText(R.string.teaching)).check(doesNotExist())
            onView(withText(R.string.reduced_search)).check(matches(isDisplayed()))
            pressBack()
            onView(withText(R.string.settings)).perform(scrollTo(), click())
            onView(withText(R.string.submit_stable_human_moves_automatically)).perform(scrollTo()).check(matches(isDisplayed()))
        }
    }
    @Test fun keystoreRoundtripReplacementAndAutosaveRecovery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vault = Credentials(context)
        val secret = "test-only-secret-never-a-provider-key"
        vault.put("instrumentation", secret)
        assertEquals(secret, Credentials(context).get("instrumentation"))
        val stored = context.getSharedPreferences("credentials", Context.MODE_PRIVATE).getString("instrumentation", "")!!
        assertFalse(stored.contains(secret))
        vault.put("instrumentation", "replacement")
        assertEquals("replacement", vault.get("instrumentation"))
        val game = GoGame(9); game.play(10); game.play(null)
        GameStore(context).save(game.json(), "cloud")
        val restored = GoGame.restore(GameStore(context).all().first { it.getString("id") == game.id })
        assertArrayEquals(game.board, restored.board)
        assertEquals(game.sgf(), restored.sgf())
        val path = java.io.File(context.filesDir, "games/cloud-${game.id}.json")
        val interrupted = android.util.AtomicFile(path).startWrite()
        interrupted.write("partial".toByteArray()); interrupted.close()
        val recovered = GoGame.restore(GameStore(context).all().first { it.getString("id") == game.id })
        assertEquals(game.sgf(), recovered.sgf())
        android.util.AtomicFile(path).delete()
        context.getSharedPreferences("credentials", Context.MODE_PRIVATE).edit().remove("instrumentation").commit()
    }
    @Test fun appearanceAndConnectionsAreAccessibleFromHome() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val old = prefs.getBoolean("lightMode", false)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withText(R.string.settings)).perform(scrollTo(), click())
                onView(withText(R.string.light)).perform(scrollTo(), click())
                assertTrue(prefs.getBoolean("lightMode", false))
                onView(withText(R.string.connections)).perform(scrollTo(), click())
                onView(withText(androidx.core.content.ContextCompat.getContextForLanguage(context).getString(R.string.connect_to, "Read19"))).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText(R.string.advanced_setup)).perform(scrollTo(), click())
                onView(withText(R.string.configure_via_phone)).check(matches(isDisplayed()))
                onView(withText("Read19")).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText(R.string.kifubara_experimental)).perform(scrollTo()).check(matches(isDisplayed()))
                onView(withText(R.string.local_computer)).perform(scrollTo(), click())
                onView(withText(R.string.find_local_computer)).perform(scrollTo()).check(matches(isDisplayed()))
            }
        } finally {
            prefs.edit().putBoolean("lightMode", old).commit()
        }
        context.stopService(Intent(context, TrainingService::class.java))
    }
}
