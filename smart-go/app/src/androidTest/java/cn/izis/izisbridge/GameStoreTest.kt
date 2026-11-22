package cn.izis.izisbridge

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class GameStoreTest {
    @Test fun gameMetadataSurvivesAutosaveAndDeletionRemovesTheRecord() {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = UUID.randomUUID().toString()
        val directory = File(target.cacheDir, prefix)
        val isolated = object : ContextWrapper(target) {
            override fun getFilesDir() = directory
            override fun getSharedPreferences(name: String, mode: Int) =
                target.getSharedPreferences("$prefix-$name", mode)
        }
        try {
            val store = GameStore(isolated)
            val game = GoGame(9)
            store.save(game.json(), "cloud")
            val saved = store.all().single()
            store.rename(saved, "Evening game")
            store.favorite(saved, true)
            game.play(40)
            store.save(game.json(), "cloud")
            val reopened = GameStore(isolated)
            val record = reopened.all().single()
            assertEquals("Evening game", reopened.title(record))
            assertTrue(reopened.favorite(record))
            assertEquals(1, record.getJSONArray("moves").length())
            reopened.delete(record)
            assertTrue(GameStore(isolated).all().isEmpty())
        } finally {
            directory.deleteRecursively()
            target.deleteSharedPreferences("$prefix-game_labels")
        }
    }
}
