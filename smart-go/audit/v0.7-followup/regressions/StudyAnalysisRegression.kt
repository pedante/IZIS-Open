package cn.izis.izisbridge

import android.os.Handler
import org.json.JSONObject

internal class TrainingService {
    val credentials = Credentials()
    fun reviewQuery(query: JSONObject, result: (Result<JSONObject>) -> Unit): () -> Unit = error("Unexpected desktop request")
}
internal class Credentials {
    fun get(name: String) = if (name == "cloud") "fixture" else null
}
internal enum class ConnectionState { CONNECTING, CONNECTED }
internal class Read19Connection(changed: () -> Unit, private val completed: (String, JSONObject?) -> Unit,
                                experimental: Boolean) {
    companion object {
        lateinit var latest: Read19Connection
        var next = 0
    }
    val status = Status()
    class Status(var state: ConnectionState = ConnectionState.CONNECTING, var message: String = "")
    var connected = false
    var lastId = ""
    var cancelled: String? = null
    init { latest = this }
    fun configure(credential: String) = Unit
    fun connect() { connected = true; status.state = ConnectionState.CONNECTED }
    fun analyze(query: JSONObject) = "query-${++next}".also { lastId = it }
    fun disconnect(id: String? = null) { cancelled = id; connected = false }
    fun deliver(id: String = lastId, marker: String = "current") = completed(id, JSONObject().put("marker", marker))
}

fun main() {
    val handler = Handler()
    val analysis = StudyAnalysis(handler, TrainingService())
    val events = mutableListOf<Pair<String, Result<StudyEvaluation>>>()
    fun start(tag: String) = analysis.analyze(StudyEngine.READ19, JSONObject().put("maxVisits", 64)) { events.add(tag to it) }

    start("A")
    handler.advanceTo(0)
    val first = Read19Connection.latest
    val idA = first.lastId
    handler.advanceTo(100)
    first.deliver(marker = "only A")
    handler.advanceTo(100)
    start("B")
    handler.advanceTo(100)
    val idB = first.lastId
    check(idB != idA)
    handler.advanceTo(95_000)
    check(analysis.busy && events.map { it.first } == listOf("A")) { "A's deadline ended B" }
    first.deliver(idA, "stale A")
    handler.advanceTo(95_050)
    check(analysis.busy && events.size == 1) { "A's duplicate completed B" }
    handler.advanceTo(95_100)
    check(!analysis.busy && events.last().first == "B" && events.last().second.exceptionOrNull()?.message == "Read19 timed out")
    check(events.size == 2)

    start("C")
    handler.advanceTo(95_100)
    val cancelled = Read19Connection.latest
    val idC = cancelled.lastId
    analysis.close()
    check(!analysis.busy && cancelled.cancelled == idC)
    start("D")
    handler.advanceTo(95_110)
    val replacement = Read19Connection.latest
    cancelled.deliver(idC, "late C")
    handler.advanceTo(95_120)
    check(analysis.busy && events.size == 2) { "Cancelled C delivered into D" }
    replacement.deliver(marker = "only D")
    handler.advanceTo(95_120)
    replacement.deliver(marker = "duplicate D")
    handler.advanceTo(195_000)
    check(!analysis.busy && events.map { it.first } == listOf("A", "B", "D"))
    check(events.last().second.getOrThrow().result.getString("marker") == "only D")
    println("PASS: A cannot time out B, B expires at its own deadline, cancelled C cannot deliver into D, and D finishes once.")
}
