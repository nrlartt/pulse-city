package com.pulsecity.app.data

import com.pulsecity.app.data.SeekerStatus.NOT_HELD
import com.pulsecity.app.data.SeekerStatus.UNAVAILABLE
import com.pulsecity.app.data.SeekerStatus.VERIFIED
import org.junit.Assert.assertEquals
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

    @Test
    fun skrRequiresPositiveRawBalanceOfTheOfficialMintInTheConnectedWallet() {
        val skr = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
        val wallet = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"
        val different = "5mXbkqKz883aufhAsx3p5Z1NcvD2ppZbdTTznM6oUKLj"
        assertTrue(SeekerVerifier.isSkrHolding(skr, wallet, wallet, "1"))
        assertTrue(SeekerVerifier.isSkrHolding(skr, wallet, wallet, "18446744073709551615"))
        assertFalse(SeekerVerifier.isSkrHolding(different, wallet, wallet, "10"))
        assertFalse(SeekerVerifier.isSkrHolding(skr, different, wallet, "10"))
        for (invalid in listOf("0", "-1", "0.01", "18446744073709551616", "")) {
            assertFalse(SeekerVerifier.isSkrHolding(skr, wallet, wallet, invalid))
        }
    }

    @Test
    fun eitherCredentialGrantsAccessIndependently() {
        assertTrue(SeekerAccess(VERIFIED, UNAVAILABLE).unlocked)
        assertTrue(SeekerAccess(UNAVAILABLE, VERIFIED).unlocked)
        assertFalse(SeekerAccess(NOT_HELD, UNAVAILABLE).unlocked)
        assertFalse(SeekerAccess(NOT_HELD, NOT_HELD).unlocked)
    }

    @Test
    fun cachedAccessRetainsOnlyPreviouslyVerifiedButCurrentlyUnavailableProof() {
        val outage = SeekerAccess(NOT_HELD, UNAVAILABLE)
        assertEquals(SeekerAccess(NOT_HELD, VERIFIED), outage.retainingCachedProof(false, true))
        assertEquals(outage, outage.retainingCachedProof(true, false))
        assertFalse(SeekerAccess(NOT_HELD, NOT_HELD).retainingCachedProof(true, true).unlocked)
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
