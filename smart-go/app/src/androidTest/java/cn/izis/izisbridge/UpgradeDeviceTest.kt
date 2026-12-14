package cn.izis.izisbridge

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.UUID

/** Run seed, install the new APK with -r, then run verify and restart in separate processes. */
class UpgradeDeviceTest {
    @Test fun preserveProfile() {
        val phase = InstrumentationRegistry.getArguments().getString("upgrade")
        assumeTrue(phase != null && android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixture = context.getSharedPreferences("upgrade-test", Context.MODE_PRIVATE)
        val ui = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val store = GameStore(context)
        val vault = Credentials(context)
        val key = "upgrade-test"
        fun digest(value: String) = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
        if (phase == "seed") {
            check(fixture.all.isEmpty() && vault.get(key) == null)
            val secret = UUID.randomUUID().toString()
            val game = GoGame(9).apply { play(10); play(40) }
            check(fixture.edit().putString("id", game.id).putString("sgf", game.sgf())
                .putString("hash", digest(secret)).putBoolean("set", ui.contains("lightMode"))
                .putBoolean("light", ui.getBoolean("lightMode", false)).commit())
            vault.put(key, secret)
            store.save(game.json(), "cloud")
            check(ui.edit().putBoolean("lightMode", true).commit())
            return
        }
        check(phase == "verify" || phase == "restart")
        val saved = store.all().single { it.getString("id") == fixture.getString("id", null) }
        assertEquals(fixture.getString("sgf", null), GoGame.restore(saved).sgf())
        assertEquals(fixture.getString("hash", null), digest(requireNotNull(vault.get(key))))
        assertTrue(ui.getBoolean("lightMode", false))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                if (phase == "verify") {
                    fixture.edit().putString("locale", AppCompatDelegate.getApplicationLocales().toLanguageTags()).commit()
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-Hans"))
                } else {
                    assertEquals("设置", it.getString(R.string.settings))
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(fixture.getString("locale", "")))
                }
            }
        }
        if (phase == "restart") {
            store.delete(saved)
            vault.remove(key)
            if (fixture.getBoolean("set", false)) ui.edit().putBoolean("lightMode", fixture.getBoolean("light", false)).commit()
            else ui.edit().remove("lightMode").commit()
            fixture.edit().clear().commit()
        }
    }
}
