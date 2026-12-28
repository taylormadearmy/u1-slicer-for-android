package com.u1.slicer.printer

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

internal class BambuKeyChanged : CertificateException(MESSAGE) {
    companion object {
        const val MESSAGE = "Printer TLS key changed. Verify the printer and network before resetting trust in printer settings."
    }
}

// Firmware can use different self-signed identities for different services.
internal enum class BambuTls {
    MQTT, FTPS, JPEG, RTSPS;

    fun socketFactory(serial: String): SSLSocketFactory =
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(BambuTrustManager(serial, this@BambuTls) { pins }), null)
        }.socketFactory

    companion object {
        lateinit var pins: BambuPins
            private set

        fun initialize(directory: File) {
            pins = BambuPins(File(directory, "bambu-tls"))
        }
    }
}

internal class BambuTrustManager(
    private val serial: String,
    private val service: BambuTls,
    private val pins: () -> BambuPins,
) : X509TrustManager {
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificates are unsupported")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val key = chain?.firstOrNull()?.publicKey?.encoded
        if (key == null || key.isEmpty()) throw CertificateException("Missing printer public key")
        try {
            pins().verify(serial, service, key)
        } catch (e: IOException) {
            throw CertificateException("Cannot verify stored printer key", e)
        }
    }
}

// Trust on first use. Store the public key digest, so DHCP changes and certificate
// renewals with the same key do not require re-pairing. Never replace a mismatch.
internal class BambuPins(private val directory: File) {
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun path(serial: String, service: BambuTls): java.nio.file.Path {
        if (serial.isBlank()) throw CertificateException("Printer serial is required")
        val id = Base64.getUrlEncoder().withoutPadding().encodeToString(digest(serial.trim().uppercase().toByteArray()))
        return directory.toPath().resolve("$id-$service")
    }

    private fun read(path: java.nio.file.Path) = try {
        Files.readAllBytes(path)
    } catch (_: NoSuchFileException) {
        null
    }

    @Synchronized
    fun verify(serial: String, service: BambuTls, key: ByteArray) {
        val file = path(serial, service)
        val saved = read(file)
        val fingerprint = digest(key)
        if (saved != null) {
            if (!MessageDigest.isEqual(saved, fingerprint)) throw BambuKeyChanged()
            return
        }
        Files.createDirectories(directory.toPath())
        val temp = Files.createTempFile(directory.toPath(), "pin", ".tmp")
        try {
            Files.write(temp, fingerprint)
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    @Synchronized
    fun allowLegacyCamera(serial: String, error: Throwable): Boolean =
        generateSequence(error) { it.cause }.none { it is CertificateException } &&
            read(path(serial, BambuTls.JPEG)) == null

    @Synchronized
    fun reset(serial: String) {
        BambuTls.entries.forEach { Files.deleteIfExists(path(serial, it)) }
    }
}
