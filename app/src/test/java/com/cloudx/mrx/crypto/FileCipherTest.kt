package com.cloudx.mrx.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

class FileCipherTest {

    private val random = SecureRandom()
    private val key = ByteArray(32).also { random.nextBytes(it) }

    private fun encrypt(data: ByteArray, k: ByteArray = key): ByteArray {
        val out = ByteArrayOutputStream()
        FileCipher.encrypt(ByteArrayInputStream(data), out, k)
        return out.toByteArray()
    }

    private fun decrypt(blob: ByteArray, k: ByteArray = key): ByteArray {
        val out = ByteArrayOutputStream()
        FileCipher.decrypt(ByteArrayInputStream(blob), out, k)
        return out.toByteArray()
    }

    @Test
    fun emptyFileRoundTrips() {
        assertArrayEquals(ByteArray(0), decrypt(encrypt(ByteArray(0))))
    }

    @Test
    fun smallFileRoundTrips() {
        val data = ByteArray(100).also { random.nextBytes(it) }
        assertArrayEquals(data, decrypt(encrypt(data)))
    }

    @Test
    fun multiChunkFileRoundTrips() {
        // Exactly two full chunks, and a partial third chunk.
        val data = ByteArray(FileCipher.CHUNK_SIZE * 2 + 12345).also { random.nextBytes(it) }
        assertArrayEquals(data, decrypt(encrypt(data)))
    }

    @Test
    fun exactChunkBoundaryRoundTrips() {
        val data = ByteArray(FileCipher.CHUNK_SIZE).also { random.nextBytes(it) }
        assertArrayEquals(data, decrypt(encrypt(data)))
    }

    @Test
    fun wrongKeyIsRejected() {
        val blob = encrypt(ByteArray(1000))
        val other = ByteArray(32).also { random.nextBytes(it) }
        assertThrows(CorruptFileException::class.java) { decrypt(blob, other) }
    }

    @Test
    fun flippedCiphertextByteIsRejected() {
        val blob = encrypt(ByteArray(5000))
        blob[blob.size - 1] = (blob[blob.size - 1].toInt() xor 0x01).toByte()
        assertThrows(CorruptFileException::class.java) { decrypt(blob) }
    }

    @Test
    fun truncatedFileIsRejected() {
        val blob = encrypt(ByteArray(FileCipher.CHUNK_SIZE * 2))
        assertThrows(CorruptFileException::class.java) {
            decrypt(blob.copyOf(blob.size - 500))
        }
    }

    @Test
    fun trailingDataIsRejected() {
        val blob = encrypt(ByteArray(100)) + byteArrayOf(0)
        assertThrows(CorruptFileException::class.java) { decrypt(blob) }
    }

    @Test
    fun notACloudXFileIsRejected() {
        assertThrows(CorruptFileException::class.java) {
            decrypt("hello world, not encrypted".toByteArray())
        }
    }
}
