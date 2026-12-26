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

/** Picks which words the user must re-enter, and checks their answers. */
object RecoveryCheck {
    fun pickPositions(
        random: SecureRandom = SecureRandom(),
        count: Int = 3,
        total: Int = 12
    ): List<Int> = (0 until total).shuffled(random).take(count).sorted()

    fun matches(words: List<String>, positions: List<Int>, answers: List<String>): Boolean =
        positions.size == answers.size &&
            positions.indices.all { i ->
                words[positions[i]] == answers[i].trim().lowercase()
            }
}
