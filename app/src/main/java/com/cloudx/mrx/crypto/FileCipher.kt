package com.cloudx.mrx.crypto

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class CorruptFileException(message: String) : Exception(message)

/**
 * Chunked file encryption with a random per-file DEK (AES-256-GCM).
 *
 * Layout:
 *   magic "CDX1" | version (1 byte) | fileId (16) | wrappedDEK (60)
 *   then per chunk: lastFlag (1) | nonce (12) | length (4) | ciphertext+tag
 *
 * The wrapped DEK is sealed under the master key with fileId as AAD.
 * Each chunk's AAD binds fileId, chunk index, and whether it is the last chunk.
 * So tampering, reordering, dropping chunks, and truncation are all detected.
 *
 * decrypt() writes plaintext as it goes. Callers must write to a temp file and
 * delete it when CorruptFileException is thrown.
 */
object FileCipher {
    private val MAGIC = byteArrayOf(0x43, 0x44, 0x58, 0x31) // "CDX1"
    private const val VERSION = 1
    const val CHUNK_SIZE = 1 shl 20 // 1 MiB plaintext per chunk
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16
    private const val DEK_BYTES = 32
    private const val FILE_ID_BYTES = 16
    private const val WRAPPED_DEK_BYTES = NONCE_BYTES + DEK_BYTES + TAG_BYTES
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private val DEK_LABEL = "dek".toByteArray(Charsets.UTF_8)
    private val random = SecureRandom()

    fun encrypt(input: InputStream, output: OutputStream, masterKey: ByteArray) {
        val fileId = ByteArray(FILE_ID_BYTES).also { random.nextBytes(it) }
        val dek = ByteArray(DEK_BYTES).also { random.nextBytes(it) }
        val out = DataOutputStream(output)
        try {
            out.write(MAGIC)
            out.writeByte(VERSION)
            out.write(fileId)
            out.write(seal(masterKey, dek, fileId + DEK_LABEL))

            var current = readChunk(input)
            var index = 0L
            while (true) {
                val next = readChunk(input)
                val last = next.isEmpty()
                writeChunk(out, dek, fileId, index, last, current)
                if (last) break
                current = next
                index++
            }
            out.flush()
        } finally {
            dek.fill(0)
        }
    }

    fun decrypt(input: InputStream, output: OutputStream, masterKey: ByteArray) {
        try {
            val inp = DataInputStream(input)
            val magic = ByteArray(MAGIC.size).also { inp.readFully(it) }
            if (!magic.contentEquals(MAGIC)) throw CorruptFileException("not a CloudX file")
            if (inp.readUnsignedByte() != VERSION) throw CorruptFileException("unsupported version")
            val fileId = ByteArray(FILE_ID_BYTES).also { inp.readFully(it) }
            val wrapped = ByteArray(WRAPPED_DEK_BYTES).also { inp.readFully(it) }

            val dek = try {
                open(masterKey, wrapped, fileId + DEK_LABEL)
            } catch (e: AEADBadTagException) {
                throw CorruptFileException("wrong key or damaged header")
            }
            try {
                var index = 0L
                while (true) {
                    val last = when (inp.readUnsignedByte()) {
                        0 -> false
                        1 -> true
                        else -> throw CorruptFileException("bad chunk flag")
                    }
                    val nonce = ByteArray(NONCE_BYTES).also { inp.readFully(it) }
                    val len = inp.readInt()
                    if (len < TAG_BYTES || len > CHUNK_SIZE + TAG_BYTES) {
                        throw CorruptFileException("bad chunk length")
                    }
                    val ct = ByteArray(len).also { inp.readFully(it) }
                    val plain = try {
                        gcm(Cipher.DECRYPT_MODE, dek, nonce, chunkAad(fileId, index, last), ct)
                    } catch (e: AEADBadTagException) {
                        throw CorruptFileException("chunk $index failed verification")
                    }
                    output.write(plain)
                    if (last) {
                        if (input.read() != -1) throw CorruptFileException("data after last chunk")
                        break
                    }
                    index++
                }
                output.flush()
            } finally {
                dek.fill(0)
            }
        } catch (e: EOFException) {
            throw CorruptFileException("file is truncated")
        }
    }

    private fun writeChunk(
        out: DataOutputStream,
        dek: ByteArray,
        fileId: ByteArray,
        index: Long,
        last: Boolean,
        plain: ByteArray
    ) {
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        val ct = gcm(Cipher.ENCRYPT_MODE, dek, nonce, chunkAad(fileId, index, last), plain)
        out.writeByte(if (last) 1 else 0)
        out.write(nonce)
        out.writeInt(ct.size)
        out.write(ct)
    }

    private fun readChunk(input: InputStream): ByteArray {
        val buf = ByteArray(CHUNK_SIZE)
        var filled = 0
        while (filled < CHUNK_SIZE) {
            val n = input.read(buf, filled, CHUNK_SIZE - filled)
            if (n == -1) break
            filled += n
        }
        return buf.copyOf(filled)
    }

    private fun chunkAad(fileId: ByteArray, index: Long, last: Boolean): ByteArray =
        fileId +
            ByteBuffer.allocate(8).putLong(index).array() +
            byteArrayOf(if (last) 1 else 0)

    private fun seal(key: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        return nonce + gcm(Cipher.ENCRYPT_MODE, key, nonce, aad, plain)
    }

    private fun open(key: ByteArray, blob: ByteArray, aad: ByteArray): ByteArray {
        val nonce = blob.copyOfRange(0, NONCE_BYTES)
        return gcm(Cipher.DECRYPT_MODE, key, nonce, aad, blob.copyOfRange(NONCE_BYTES, blob.size))
    }

    private fun gcm(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(data)
    }
}
