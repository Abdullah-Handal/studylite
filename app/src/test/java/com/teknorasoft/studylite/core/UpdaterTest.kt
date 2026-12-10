package com.teknorasoft.studylite.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test fun sameVersionIsNone() = assertEquals(UpdateState.NONE, Updater.decide(current = 1, latest = 1, min = 1))
    @Test fun newerIsOptional() = assertEquals(UpdateState.OPTIONAL, Updater.decide(1, 2, 1))
    @Test fun belowMinIsRequired() = assertEquals(UpdateState.REQUIRED, Updater.decide(1, 2, 2))
    // a min above the published version is a typo: never lock everyone out
    @Test fun minAboveLatestIsIgnored() = assertEquals(UpdateState.OPTIONAL, Updater.decide(1, 2, 5))
    @Test fun olderFeedIsNone() = assertEquals(UpdateState.NONE, Updater.decide(3, 2, 2))

    @Test fun noteLinesDropBulletsAndBlanks() =
        assertEquals(listOf("New page", "Fixes - small"), Updater.noteLines("• New page\n\n - Fixes - small \n"))

    @Test fun shaChecks() {
        assertTrue(Updater.validSha("a".repeat(64)))
        assertTrue(Updater.validSha("0123456789abcdefABCDEF".padEnd(64, '0')))
        assertFalse(Updater.validSha("a".repeat(63)))
        assertFalse(Updater.validSha("g".repeat(64)))
    }
}
