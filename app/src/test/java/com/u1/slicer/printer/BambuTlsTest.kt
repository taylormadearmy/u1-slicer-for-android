package com.u1.slicer.printer

import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.security.KeyStore
import java.security.cert.CertificateException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BambuTlsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun selfSignedHandshakePersistsAcrossRestartAndRejectsSubstitution() {
        val original = server("original")
        val replacement = server("replacement")
        BambuTls.initialize(temp.root)
        handshake(original, " abc ")
        BambuTls.initialize(temp.root)
        handshake(original, "ABC")
        val failure = assertThrows(SSLHandshakeException::class.java) { handshake(replacement, "ABC") }
        assertEquals(BambuKeyChanged.MESSAGE, DefaultBambuLanClient.mapConnectionError(IOException(failure)))
        handshake(original, "ABC")
        BambuTls.pins.reset("abc")
        handshake(replacement, "ABC")
    }

    @Test fun serviceAndSerialPinsAreIndependentAndResetIsScoped() {
        val pins = BambuPins(temp.root)
        val one = byteArrayOf(1)
        val two = byteArrayOf(2)
        BambuTls.entries.forEach { service ->
            pins.verify("A", service, byteArrayOf(service.ordinal.toByte()))
            pins.verify("B", service, one)
        }
        pins.reset("a")
        BambuTls.entries.forEach { service ->
            pins.verify("A", service, two)
            assertThrows(BambuKeyChanged::class.java) { pins.verify("B", service, two) }
        }
    }

    @Test fun legacyCameraFallbackNeverBypassesCertificateFailureOrSavedKey() {
        val pins = BambuPins(temp.root)
        assertTrue(pins.allowLegacyCamera("A", IOException()))
        assertFalse(pins.allowLegacyCamera("A", IOException(CertificateException())))
        pins.verify("A", BambuTls.JPEG, byteArrayOf(1))
        assertFalse(pins.allowLegacyCamera("A", IOException()))
    }

    @Test fun missingIdentityAndClientCertificatesFailClosed() {
        val pins = BambuPins(temp.root)
        val manager = BambuTrustManager("A", BambuTls.FTPS) { pins }
        assertThrows(CertificateException::class.java) { manager.checkServerTrusted(emptyArray(), "RSA") }
        assertThrows(CertificateException::class.java) { manager.checkClientTrusted(null, null) }
        assertThrows(CertificateException::class.java) { pins.verify(" ", BambuTls.MQTT, byteArrayOf(1)) }
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun corruptedPinIsNotEnrolledAgain() {
        val pins = BambuPins(temp.root)
        pins.verify("A", BambuTls.MQTT, byteArrayOf(1))
        temp.root.listFiles()!!.single().writeBytes(byteArrayOf())
        assertThrows(BambuKeyChanged::class.java) { pins.verify("A", BambuTls.MQTT, byteArrayOf(1)) }
    }

    private fun server(name: String): SSLContext {
        val file = File(temp.root, "$name.p12")
        val tool = File(System.getProperty("java.home"), "bin/keytool")
        val process = ProcessBuilder(
            tool.absolutePath, "-genkeypair", "-storetype", "PKCS12", "-keystore", file.absolutePath,
            "-storepass", "test-only", "-keyalg", "EC", "-dname", "CN=printer", "-alias", "printer",
        ).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertEquals(output, 0, process.waitFor())
        val password = "test-only".toCharArray()
        val store = KeyStore.getInstance("PKCS12")
        file.inputStream().use { store.load(it, password) }
        val km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        km.init(store, password)
        return SSLContext.getInstance("TLS").apply { init(km.keyManagers, null, null) }
    }

    private fun handshake(server: SSLContext, serial: String) {
        val host = InetAddress.getLoopbackAddress()
        server.serverSocketFactory.createServerSocket(0, 1, host).use { listener ->
            listener.soTimeout = 5000
            val accepted = CompletableFuture.runAsync {
                (listener.accept() as SSLSocket).use {
                    it.soTimeout = 5000
                    it.startHandshake()
                    it.outputStream.write(42)
                }
            }
            (BambuTls.MQTT.socketFactory(serial).createSocket(host, listener.localPort) as SSLSocket).use {
                it.soTimeout = 5000
                it.startHandshake()
                assertEquals(42, it.inputStream.read())
            }
            accepted.get(5, TimeUnit.SECONDS)
        }
    }
}
