package com.u1.slicer.bambu

import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StreamCleanEntryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun cleansFromOpenArchiveAfterUnlink() {
        val source = folder.newFile()
        val mesh = "<vertex x=\"1\"/>\n".repeat(8000)
        ZipOutputStream(source.outputStream()).use {
            it.putNextEntry(ZipEntry("part.model"))
            it.write(("<object p:UUID=\"abc\" type=\"other\">\n" + mesh).toByteArray())
        }
        val result = folder.newFile()
        // Windows defers deletion of an open file until close.
        val unix = File.separatorChar == '/'
        val mode = if (unix) ZipFile.OPEN_READ else ZipFile.OPEN_READ or ZipFile.OPEN_DELETE
        ZipFile(source, mode).use { zip ->
            writeEmbeddedZip(result, open = { file ->
                object : FilterOutputStream(file.outputStream()) {
                    override fun write(b: Int) {
                        // The first ZIP header byte separates the CRC and copy passes.
                        if (unix && source.exists()) assertTrue(source.delete())
                        super.write(b)
                    }
                }
            }) {
                streamCleanEntry(zip, zip.entries().nextElement(), it, false)
            }
        }
        assertFalse(source.exists())
        ZipFile(result).use { zip ->
            val part = zip.getEntry("part.model")
            assertEquals(ZipEntry.STORED, part.method)
            assertEquals("<object type=\"model\">\n" + mesh, zip.getInputStream(part).bufferedReader().readText())
        }
    }

    @Test fun diskFullPreservesFailureAndRemovesPartialArchive() {
        val result = folder.newFile()
        assertEquals("ENOSPC", assertThrows(IOException::class.java) {
            writeEmbeddedZip(result, open = { file ->
                object : FilterOutputStream(file.outputStream()) {
                    var remaining = 50
                    override fun write(b: Int) {
                        if (remaining-- <= 0) throw IOException("ENOSPC")
                        super.write(b)
                    }
                }
            }) {
                it.putNextEntry(ZipEntry("part.model"))
                it.write(ByteArray(1024))
                it.closeEntry()
            }
        }.message)
        assertFalse(result.exists())
    }
}
