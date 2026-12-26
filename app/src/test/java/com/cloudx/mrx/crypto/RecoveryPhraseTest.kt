package com.cloudx.mrx.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryPhraseTest {

    @Test
    fun generatesTwelveWords() {
        assertEquals(12, RecoveryPhrase.generate().size)
    }

    @Test
    fun generatedPhraseIsValid() {
        assertTrue(RecoveryPhrase.isValid(RecoveryPhrase.generate()))
    }

    @Test
    fun knownValidAndInvalidVectors() {
        // BIP-39 zero-entropy vector is valid; twelve "abandon" has a bad checksum.
        assertTrue(RecoveryPhrase.isValid(List(11) { "abandon" } + "about"))
        assertFalse(RecoveryPhrase.isValid(List(12) { "abandon" }))
    }

    @Test
    fun unknownWordIsRejected() {
        assertFalse(RecoveryPhrase.isValid(List(11) { "abandon" } + "notaword"))
    }

    @Test
    fun checkPositionsAreDistinctSortedAndInRange() {
        val picked = RecoveryCheck.pickPositions()
        assertEquals(3, picked.size)
        assertEquals(picked.distinct(), picked)
        assertEquals(picked.sorted(), picked)
        assertTrue(picked.all { it in 0..11 })
    }

    @Test
    fun matchingIgnoresCaseAndSurroundingSpaces() {
        val words = List(12) { "w$it" }
        assertTrue(RecoveryCheck.matches(words, listOf(0, 5), listOf("  W0 ", "w5")))
        assertFalse(RecoveryCheck.matches(words, listOf(0, 5), listOf("w0", "w4")))
    }
}
