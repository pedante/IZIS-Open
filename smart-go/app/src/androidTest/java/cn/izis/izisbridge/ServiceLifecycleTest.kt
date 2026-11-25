package cn.izis.izisbridge

import android.content.*
import android.os.*
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class ServiceLifecycleTest {
    @Test fun mockValidatesScaledLightsAndRejectsInvalidCommands() {
        for (intensity in listOf("003", "006", "008")) {
            assertTrue(MockSerialService.allowed("~SHP301,r000g${intensity}b000,1#"))
        }
        assertFalse(MockSerialService.allowed("~SHP301,r000g009b000,1#"))
        assertFalse(MockSerialService.allowed("~SHP362,r000g006b000,1#"))
        assertFalse(MockSerialService.allowed("~FLL#"))
    }

    @Test fun fullSnapshotsReviewedLightCleanupAndReconnect() {
        check(Build.HARDWARE in listOf("ranchu", "goldfish"))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val base = instrumentation.targetContext
        val endpoint = Intent().setComponent(ComponentName(instrumentation.context.packageName, MockSerialService::class.java.name))
        var binder: IBinder? = null
        val monitor = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) { binder = service }
            override fun onServiceDisconnected(name: ComponentName) { binder = null }
        }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun bindService(intent: Intent, connection: ServiceConnection, flags: Int) = base.bindService(endpoint, connection, flags)
        }
        val messages = java.util.concurrent.CopyOnWriteArrayList<String>()
        fun waitFor(check: () -> Boolean) {
            val end = SystemClock.elapsedRealtime() + 10000
            while (!check() && SystemClock.elapsedRealtime() < end) {
                assertFalse(messages.toString(), messages.any { "SecurityException" in it })
                Thread.sleep(50)
            }
            assertTrue(check())
        }
        var baseline = listOf(0, 0, 0)
        fun stats(): List<Int> {
            val data = Parcel.obtain(); val reply = Parcel.obtain()
            try { binder!!.transact(100, data, reply, 0); reply.readException(); return List(3) { reply.readInt() - baseline[it] } }
            finally { data.recycle(); reply.recycle() }
        }
        fun last(): String {
            val data = Parcel.obtain(); val reply = Parcel.obtain()
            try { binder!!.transact(103, data, reply, 0); reply.readException(); reply.readInt(); return reply.readString()!! }
            finally { data.recycle(); reply.recycle() }
        }
        fun lights(): List<Pair<Long, String>> {
            val data = Parcel.obtain(); val reply = Parcel.obtain()
            try {
                binder!!.transact(106, data, reply, 0); reply.readException()
                return reply.createStringArrayList()!!.map { it.split('\t', limit = 2) }
                    .filter { it[1] != "~STA#" }.map { it[0].toLong() to it[1] }
            } finally { data.recycle(); reply.recycle() }
        }
        fun send(position: IntArray) {
            val data = Parcel.obtain(); val reply = Parcel.obtain()
            try {
                data.writeString("~SDA" + position.reversed().joinToString("") + "#")
                binder!!.transact(104, data, reply, 0); reply.readException()
            } finally { data.recycle(); reply.recycle() }
        }
        fun command(code: Int, value: Int) {
            val data = Parcel.obtain(); val reply = Parcel.obtain()
            try { data.writeInt(value); binder!!.transact(code, data, reply, 0); reply.readException() }
            finally { data.recycle(); reply.recycle() }
        }
        val board = AtomicReference<IntArray?>()
        val occupiedAt = AtomicLong()
        lateinit var hardware: BoardHardware
        instrumentation.runOnMainSync { hardware = BoardHardware(context, { messages.add(it) }, {
            board.set(it)
            if (it != null && it[60] != 0) occupiedAt.compareAndSet(0, SystemClock.elapsedRealtime())
        }) }
        assertTrue(base.bindService(endpoint, monitor, Context.BIND_AUTO_CREATE))
        try {
            waitFor { binder != null }
            baseline = stats()
            send(IntArray(361))
            command(105, 1)
            instrumentation.runOnMainSync { hardware.start(19) }
            waitFor { board.get()?.size == 361 }
            instrumentation.runOnMainSync { hardware.display(mapOf(60 to 1), 19) }
            waitFor { lights().lastOrNull()?.second == "~SHP301,r000g006b000,1#" }
            occupiedAt.set(0)
            send(IntArray(361).apply { this[60] = 1 })
            waitFor { lights().lastOrNull()?.second == "~SHP301,${LedController.OFF},1#" }
            assertTrue("Targeted off must precede 600-ms move stabilization", lights().last().first - occupiedAt.get() in 0..599)
            val count = lights().size
            instrumentation.runOnMainSync { hardware.display(mapOf(60 to 2), 19) }
            Thread.sleep(1300)
            assertEquals("Wrong-colored occupied point stays dark", count, lights().size)
            send(IntArray(361))
            waitFor { lights().lastOrNull()?.second == "~SHP301,r006g006b006,1#" }
            instrumentation.runOnMainSync { hardware.stop() }
            waitFor { stats()[1] == 1 }
            val traceFile = java.io.File(base.filesDir, "lighting-diagnostics.txt")
            waitFor { traceFile.readText().contains("service Disconnected — local binding released") }
            val trace = traceFile.readText().substringAfterLast("cleanup requested")
            assertTrue(trace.indexOf("dispatch ~RGC#") in 0 until trace.indexOf("ack=~ALC#"))
            assertTrue(trace.indexOf("ack=~ALC#") < trace.indexOf("unbind requested clean=true"))
            assertEquals("~RGC#", last())
            assertEquals(0, stats()[2])
            instrumentation.runOnMainSync { hardware.start(19) }
            waitFor { board.get()?.size == 361 && stats()[0] == 2 }
            command(105, 0)
            instrumentation.runOnMainSync { hardware.display(mapOf(60 to 2), 19) }
            waitFor { lights().lastOrNull()?.second == "~SHP301,r006g006b006,1#" }
            instrumentation.runOnMainSync { hardware.stop() }
            waitFor { stats()[1] == 2 }
            assertTrue(messages.any { it.contains("cleanup unconfirmed") })
            val timeout = traceFile.readText().substringAfterLast("cleanup requested")
            assertEquals(2, timeout.lines().count { it.endsWith("dispatch ~RGC#") })
            assertTrue(timeout.contains("unbind requested clean=false"))
            assertEquals(0, stats()[2])
            command(105, 1)
            instrumentation.runOnMainSync { hardware.start(19) }
            waitFor { board.get()?.size == 361 && stats()[0] == 3 }
            waitFor { lights().lastOrNull()?.second == "~RGC#" }
            command(101, 6)
            waitFor { !hardware.active && board.get() == null && stats()[1] == 3 }
            instrumentation.runOnMainSync { hardware.start(19) }
            waitFor { board.get()?.size == 361 && stats()[0] == 4 }
            instrumentation.runOnMainSync { hardware.stop() }
            waitFor { stats()[1] == 4 }
            assertEquals(0, stats()[2])
        } finally {
            instrumentation.runOnMainSync { hardware.stop() }
            base.unbindService(monitor)
        }
    }
}
