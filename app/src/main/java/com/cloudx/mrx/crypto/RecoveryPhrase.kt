package com.cloudx.mrx.crypto

import org.bitcoinj.crypto.MnemonicCode
import java.security.SecureRandom

/**
 * BIP-39 recovery phrase: 128 bits of entropy -> 12 English words.
 * Nothing here stores or sends the phrase. Callers must keep it in memory only.
 */
object RecoveryPhrase {
    private const val ENTROPY_BYTES = 16 // 128 bits

    fun generate(random: SecureRandom = SecureRandom()): List<String> {
        val entropy = ByteArray(ENTROPY_BYTES)
        try {
            random.nextBytes(entropy)
            return MnemonicCode.INSTANCE.toMnemonic(entropy)
        } finally {
            entropy.fill(0)
        }
    }

    fun isValid(words: List<String>): Boolean = try {
        MnemonicCode.INSTANCE.check(words)
        true
    } catch (e: Exception) {
        false
    }
}
