package cn.izis.izisbridge

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class StudyLibraryTest {
    @Test fun newestFirstSortsLocalAndOgsGamesFromTheSameDay() {
        val metadata = JSONObject().put("DT", "2026-11-23")
        val ogs = LibraryGame("ogs-123", LibrarySource.OGS, metadata, null)
        val earlier = LibraryGame("izis-earlier", LibrarySource.IZIS, metadata, null,
            JSONObject().put("saved_at", 1_795_416_000_000L))
        val later = LibraryGame("izis-later", LibrarySource.IZIS, metadata, null,
            JSONObject().put("saved_at", 1_795_419_600_000L))

        assertEquals(listOf(later, earlier, ogs), listOf(earlier, ogs, later).sortedWith(newestLibraryGamesFirst))
    }
}
