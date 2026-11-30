package room.mios

import org.junit.Test
import org.junit.Assert.*
import java.io.*
import java.nio.file.Files
import java.util.zip.*

class BackupArchiveTest {
    @Test fun streamingArchiveRoundTripsBinaryFontAndImagesWithoutBase64FontCopy() {
        val dir = Files.createTempDirectory("mio-backup-test").toFile()
        try {
            val source = File(dir, "source.font").apply { writeBytes(ByteArray(2_000_000) { (it % 251).toByte() }) }
            val settings = Settings(readingFonts = listOf(ReadingFont("f", "custom", "source.font")), readingProfiles = listOf(ReadingProfile(fontId = "f")))
            val data = sampleData().copy(avatarLibrary = listOf("original-image"))
            val output = ByteArrayOutputStream()
            BackupArchive.write(output, data, settings) { source }
            val staged = BackupArchive.read(output.toByteArray().inputStream(), dir)
            staged.use { assertEquals(data, it.data); assertEquals(settings, it.settings); assertArrayEquals(source.readBytes(), it.fonts.getValue("source.font").readBytes()) }
            assertEquals(listOf("source.font"), dir.listFiles()!!.map { it.name })
        } finally { dir.listFiles()?.forEach { it.delete() }; dir.delete() }
    }
    @Test fun zipBeyondFormerUnpackedLimitPreservesMessagesAndArchive() {
        val dir = Files.createTempDirectory("mio-large-backup").toFile()
        try {
            val archive = File(dir, "large.zip")
            val data = sampleData()
            ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                fun entry(name: String, value: String) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(value.toByteArray())
                    zip.closeEntry()
                }
                entry("format.txt", "mios-room-backup:3")
                entry("settings.json", "{}")
                zip.putNextEntry(ZipEntry("data.json"))
                val whitespace = ByteArray(1024 * 1024) { 32 }
                repeat(161) { zip.write(whitespace) }
                zip.write(codec.encodeToString(AppData.serializer(), data).toByteArray())
                zip.closeEntry()
            }
            archive.inputStream().use { BackupArchive.read(it, dir) }.use { assertEquals(data, it.data) }
        } finally { dir.deleteRecursively() }
    }
    @Test fun zipTraversalRejectedAndStagingCleaned() {
        val dir = Files.createTempDirectory("mio-backup-test").toFile()
        try {
            val output = ByteArrayOutputStream()
            ZipOutputStream(output).use { it.putNextEntry(ZipEntry("fonts/../escape.font")); it.write(byteArrayOf(1)); it.closeEntry() }
            assertTrue(runCatching { BackupArchive.read(output.toByteArray().inputStream(), dir) }.isFailure)
            assertTrue(dir.listFiles()!!.isEmpty())
        } finally { dir.delete() }
    }
}
