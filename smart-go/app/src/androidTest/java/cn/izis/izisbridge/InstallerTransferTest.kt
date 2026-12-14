package cn.izis.izisbridge

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Opt-in loopback fixture for the extracted installer's provider_emulator_proof.py. */
class InstallerTransferTest {
    @Test fun receive() {
        val args = InstrumentationRegistry.getArguments()
        val pin = args.getString("testComputer")
        assumeTrue(pin != null && android.os.Build.HARDWARE in listOf("ranchu", "goldfish"))
        val provider = requireNotNull(args.getString("testProvider"))
        require(provider in listOf("cloud", "kifubara"))
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val vault = Credentials(context)
        check(listOf("desktop", "cloud", "kifubara").all { vault.get(it) == null })
        val ready = CountDownLatch(1)
        lateinit var service: TrainingService
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                service = (binder as TrainingService.LocalBinder).service
                ready.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        check(context.bindService(Intent(context, TrainingService::class.java), connection, Context.BIND_AUTO_CREATE))
        val session = File(context.cacheDir, "installer-test-session")
        try {
            check(ready.await(10, TimeUnit.SECONDS))
            vault.put("desktop", JSONObject().put("fingerprint", pin).toString())
            val host = InetAddress.getByName("127.0.0.1") as Inet4Address
            val (tls, fingerprint, cleanup) = phoneSetupTls("127.0.0.1")
            try {
                PhoneSetupServer(context::getString, tls, host, 8, mapOf("fingerprint" to requireNotNull(pin)),
                    { name, fields ->
                        check(provider == name && fields["computer"] == pin && fields["replace"] == "yes")
                        instrument.runOnMainSync { service.configureFromPhone(name, fields) }
                        true
                    }, lifetimeMs = 30_000).use { server ->
                    session.writeText(server.url + "\n" + fingerprint)
                    check(server.serve())
                }
                val value = requireNotNull(vault.get(provider))
                val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
                check(digest == args.getString("expectedHash"))
                check(!context.getSharedPreferences("credentials", 0).getString(provider, "")!!.contains(value))
            } finally { cleanup() }
        } finally {
            session.delete()
            vault.remove(provider)
            vault.remove("desktop")
            context.unbindService(connection)
        }
    }
}
