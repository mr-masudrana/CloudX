package com.cloudx.mrx.crypto

import org.bitcoinj.crypto.MnemonicCode
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Turns the 12-word recovery phrase into a 256-bit CloudX master key.
 * Chain: BIP-39 seed (PBKDF2-HMAC-SHA512) -> HKDF-SHA256 with a fixed info label.
 */
object MasterKey {
    private const val INFO = "CloudX master key v1"
    private const val KEY_BYTES = 32

    fun fromPhrase(words: List<String>): ByteArray {
        val seed = MnemonicCode.toSeed(words, "")
        try {
            return hkdfSha256(
                ikm = seed,
                salt = ByteArray(0),
                info = INFO.toByteArray(Charsets.UTF_8),
                length = KEY_BYTES
            )
        } finally {
            seed.fill(0)
        }
    }

    /** RFC 5869 HKDF with HMAC-SHA256, built from javax.crypto.Mac. */
    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 1..255 * 32) { "invalid output length" }
        val mac = Mac.getInstance("HmacSHA256")

        val effectiveSalt = if (salt.isEmpty()) ByteArray(32) else salt
        mac.init(SecretKeySpec(effectiveSalt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val okm = ByteArray(length)
        var block = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            mac.update(block)
            mac.update(info)
            mac.update(counter.toByte())
            block = mac.doFinal()
            val n = minOf(block.size, length - pos)
            block.copyInto(okm, pos, 0, n)
            pos += n
            counter++
        }
        prk.fill(0)
        return okm
    }
}
