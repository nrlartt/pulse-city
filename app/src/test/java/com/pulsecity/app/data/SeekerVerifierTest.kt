package com.pulsecity.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class SeekerVerifierTest {
    @Test
    fun acceptsDocumentedSeekerMint() {
        assertTrue(SeekerVerifier.hasSgtExtensions(documentedMint()))
    }

    @Test
    fun rejectsMintsWithoutBothVerifiedExtensions() {
        val wrongMetadata = documentedMint().apply { this[202] = 0 }
        val wrongGroup = documentedMint().apply { this[410] = 0 }
        val truncated = documentedMint().copyOf(449)
        assertFalse(SeekerVerifier.hasSgtExtensions(wrongMetadata))
        assertFalse(SeekerVerifier.hasSgtExtensions(wrongGroup))
        assertFalse(SeekerVerifier.hasSgtExtensions(truncated))
    }

    // Public mainnet mint 5mXbkqKz883aufhAsx3p5Z1NcvD2ppZbdTTznM6oUKLj from Solana Mobile's SGT docs.
    private fun documentedMint(): ByteArray = Base64.getDecoder().decode(
        "AQAAAOWKqhdAvydh2LouHq0lKwjraNJka0hmiNGggbQhTCm9AQAAAAAAAAAAAQEAAADliqoXQL8nYdi6Lh6tJSsI" +
            "62jSZGtIZojRoIG0IUwpvQAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAARIAQADliqoXQL8nYdi6Lh6tJSsI62jSZGtIZojRoIG0" +
            "IUwpveWJkm0XmBofiHcH5IkGhI6YGUP+gVGTmnUrqnPiEJ7pDAAgAOWKqhdAvydh2LouHq0lKwjraNJka0hmiNGg" +
            "gbQhTCm9AwAgAOWKqhdAvydh2LouHq0lKwjraNJka0hmiNGggbQhTCm9FgBAAOWKqhdAvydh2LouHq0lKwjraNJk" +
            "a0hmiNGggbQhTCm9Rtbm56e2Wpp6IcN4mzsGGaAfQo0zuMd+o6vhmFUcUrgXAEgARtbm56e2Wpp6IcN4mzsGGaAf" +
            "Qo0zuMd+o6vhmFUcUrjliZJtF5gaH4h3B+SJBoSOmBlD/oFRk5p1K6pz4hCe6RQAAAAAAAAA",
    )
}
