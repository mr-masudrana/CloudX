package com.cloudx.mrx.manifest

import com.cloudx.mrx.crypto.FileCipher
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Turns a [Manifest] into encrypted bytes and back. Uses the same encryption as file contents. */
object ManifestCodec {
    private val json = Json {
        ignoreUnknownKeys = true // newer versions can add fields without breaking older app builds
        encodeDefaults = true
    }

    fun seal(manifest: Manifest, masterKey: ByteArray): ByteArray {
        val plain = json.encodeToString(Manifest.serializer(), manifest).toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        FileCipher.encrypt(ByteArrayInputStream(plain), out, masterKey)
        return out.toByteArray()
    }

    fun open(sealed: ByteArray, masterKey: ByteArray): Manifest {
        val out = ByteArrayOutputStream()
        FileCipher.decrypt(ByteArrayInputStream(sealed), out, masterKey)
        return json.decodeFromString(Manifest.serializer(), out.toString(Charsets.UTF_8.name()))
    }
}
