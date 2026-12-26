package com.cloudx.mrx.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MasterKeyTest {

    private fun hex(s: String): ByteArray =
        ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    @Test
    fun hkdfMatchesRfc5869TestCase1() {
        val okm = MasterKey.hkdfSha256(
            ikm = ByteArray(22) { 0x0b },
            salt = hex("000102030405060708090a0b0c"),
            info = hex("f0f1f2f3f4f5f6f7f8f9"),
            length = 42
        )
        assertArrayEquals(
            hex("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"),
            okm
        )
    }

    @Test
    fun sameWordsGiveSameKey() {
        val words = RecoveryPhrase.generate()
        assertArrayEquals(MasterKey.fromPhrase(words), MasterKey.fromPhrase(words))
    }

    @Test
    fun differentWordsGiveDifferentKey() {
        val a = RecoveryPhrase.generate()
        val b = RecoveryPhrase.generate()
        assertFalse(a == b)
        assertFalse(MasterKey.fromPhrase(a).contentEquals(MasterKey.fromPhrase(b)))
    }

    @Test
    fun keyIs32Bytes() {
        assertEquals(32, MasterKey.fromPhrase(RecoveryPhrase.generate()).size)
    }
}
