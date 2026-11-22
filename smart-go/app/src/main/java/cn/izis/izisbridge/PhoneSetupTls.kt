package cn.izis.izisbridge

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.cert.X509Certificate
import java.util.Date
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.X509KeyManager
import javax.security.auth.x500.X500Principal

internal fun phoneSetupTls(host: String): Triple<SSLContext, String, () -> Unit> {
    val alias = "smartgo.phone.setup.${UUID.randomUUID()}"
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val cleanup = { runCatching { store.deleteEntry(alias) }; Unit }
    try {
        val now = System.currentTimeMillis()
        val key = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply {
            initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048)
                // Android 7 Conscrypt supplies a precomputed digest to the RSA signer.
                .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1, KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                .setCertificateSubject(X500Principal("CN=$host"))
                .setCertificateNotBefore(Date(now - 3_600_000))
                .setCertificateNotAfter(Date(now + 600_000))
                .build())
        }.generateKeyPair()
        val certificate = store.getCertificate(alias) as X509Certificate
        certificate.verify(key.public)
        val manager = object : X509KeyManager {
            override fun getServerAliases(type: String, issuers: Array<out Principal>?) =
                if (type == "RSA") arrayOf(alias) else null
            override fun chooseServerAlias(type: String, issuers: Array<out Principal>?, socket: Socket?) =
                getServerAliases(type, issuers)?.first()
            override fun getClientAliases(type: String, issuers: Array<out Principal>?) = null
            override fun chooseClientAlias(types: Array<out String>, issuers: Array<out Principal>?, socket: Socket?) = null
            override fun getCertificateChain(name: String) = if (name == alias) arrayOf(certificate) else null
            override fun getPrivateKey(name: String) = if (name == alias) key.private else null
        }
        val context = SSLContext.getInstance("TLSv1.2").apply { init(arrayOf(manager), null, null) }
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            .joinToString(":") { "%02X".format(it) }
        return Triple(context, fingerprint, cleanup)
    } catch (e: Exception) {
        cleanup()
        throw e
    }
}
