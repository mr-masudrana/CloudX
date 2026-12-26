package com.cloudx.mrx.manifest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import com.cloudx.mrx.crypto.CorruptFileException
import java.security.SecureRandom

class ManifestTest {

    private val key = ByteArray(32).also { SecureRandom().nextBytes(it) }

    private fun sample(): Manifest = Manifest(updatedAtEpochSec = 100)
        .addFolder("/Photos")
        .add(ManifestEntry("id-1", "a.jpg", "/Photos", 10, "image/jpeg", null, 1))
        .add(ManifestEntry("id-2", "b.pdf", "/", 20, null, null, 2))

    @Test
    fun sealAndOpenRoundTrips() {
        assertEquals(sample(), ManifestCodec.open(ManifestCodec.seal(sample(), key), key))
    }

    @Test
    fun sealedBytesDoNotContainPlainNames() {
        val blob = String(ManifestCodec.seal(sample(), key), Charsets.ISO_8859_1)
        assertFalse(blob.contains("a.jpg"))
        assertFalse(blob.contains("/Photos"))
    }

    @Test
    fun wrongKeyIsRejected() {
        val blob = ManifestCodec.seal(sample(), key)
        val other = ByteArray(32).also { SecureRandom().nextBytes(it) }
        assertThrows(CorruptFileException::class.java) { ManifestCodec.open(blob, other) }
    }

    @Test
    fun tamperedManifestIsRejected() {
        val blob = ManifestCodec.seal(sample(), key)
        blob[blob.size - 1] = (blob[blob.size - 1].toInt() xor 1).toByte()
        assertThrows(CorruptFileException::class.java) { ManifestCodec.open(blob, key) }
    }

    @Test
    fun renameKeepsIdAndMoveChangesFolder() {
        val m = sample()
            .update("id-1") { it.copy(name = "renamed.jpg") }
            .update("id-2") { it.copy(folder = "/Photos") }
        assertEquals("renamed.jpg", m.entries.first { it.id == "id-1" }.name)
        assertEquals(listOf("id-1", "id-2"), m.entriesIn("/Photos").map { it.id })
    }

    @Test
    fun trashHidesFromFolderAndListsInTrash() {
        val m = sample().update("id-1") { it.copy(folder = Manifest.TRASH_PATH, trashedFrom = "/Photos") }
        assertEquals(emptyList<String>(), m.entriesIn("/Photos").map { it.id })
        assertEquals(listOf("id-1"), m.trashed().map { it.id })
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val blob = ManifestCodec.seal(sample(), key)
        // Newer app versions may add fields; older versions must still read the manifest.
        val json = """{"version":1,"updatedAtEpochSec":5,"future":"x","entries":[]}"""
        val out = java.io.ByteArrayOutputStream()
        com.cloudx.mrx.crypto.FileCipher.encrypt(json.byteInputStream(), out, key)
        assertEquals(0, ManifestCodec.open(out.toByteArray(), key).entries.size)
        assertFalse(blob.isEmpty())
    }
}
