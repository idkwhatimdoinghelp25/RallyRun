package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class RingRecoveryTest {
    private val hash="a".repeat(64)
    private val base="https://${RingRecovery.HOST}/auth/v1/verify"
    private val link get()="$base?token=$hash&type=recovery"
    @Test fun defaultEmailLinkAccepted() { assertEquals(hash,RingRecovery.tokenHash(link)) }
    @Test fun hashParameterAccepted() { assertEquals(hash,RingRecovery.tokenHash("$base?type=recovery&token_hash=$hash")) }
    @Test fun surroundingWhitespaceAllowed() { assertEquals(hash,RingRecovery.tokenHash(" \n$link \n")) }
    @Test fun configuredRedirectIgnoredNotFollowed() { assertEquals(hash,RingRecovery.tokenHash("$link&redirect_to=http%3A%2F%2Flocalhost%3A3000")) }
    @Test fun standardHttpsPortAccepted() { assertEquals(hash,RingRecovery.tokenHash(link.replace("/auth",":443/auth"))) }
    @Test fun nonStandardPortRejected() { assertNull(RingRecovery.tokenHash(link.replace("/auth",":444/auth"))) }
    @Test fun httpRejected() { assertNull(RingRecovery.tokenHash(link.replace("https:","http:"))) }
    @Test fun differentProjectRejected() { assertNull(RingRecovery.tokenHash(link.replace(RingRecovery.HOST,"other.supabase.co"))) }
    @Test fun hostSuffixSpoofRejected() { assertNull(RingRecovery.tokenHash(link.replace(RingRecovery.HOST,RingRecovery.HOST+".example.invalid"))) }
    @Test fun credentialsInLinkRejected() { assertNull(RingRecovery.tokenHash(link.replace("https://","https://someone@"))) }
    @Test fun wrongPathRejected() { assertNull(RingRecovery.tokenHash(link.replace("/verify","/user"))) }
    @Test fun signupLinkRejected() { assertNull(RingRecovery.tokenHash(link.replace("recovery","signup"))) }
    @Test fun missingRecoveryTypeRejected() { assertNull(RingRecovery.tokenHash("$base?token=$hash")) }
    @Test fun duplicateTypesRejected() { assertNull(RingRecovery.tokenHash("$link&type=recovery")) }
    @Test fun duplicateTokensRejected() { assertNull(RingRecovery.tokenHash("$link&token=$hash")) }
    @Test fun alternateDuplicateTokenRejected() { assertNull(RingRecovery.tokenHash("$link&token_hash=$hash")) }
    @Test fun shortTokenRejected() { assertNull(RingRecovery.tokenHash(link.replace(hash,"123"))) }
    @Test fun malformedEncodingRejected() { assertNull(RingRecovery.tokenHash("$link&redirect_to=%XX")) }
    @Test fun fragmentTokensNotAccepted() { assertNull(RingRecovery.tokenHash("$link#access_token=secret")) }
    @Test fun localhostBrowserLandingNotAccepted() { assertNull(RingRecovery.tokenHash("http://localhost:3000/#access_token=secret&type=recovery")) }
    @Test fun hugeLinkRejected() { assertNull(RingRecovery.tokenHash("$link&x="+"x".repeat(4096))) }
    @Test fun blankLinkRejected() { assertNull(RingRecovery.tokenHash(" ")) }
    @Test fun emailValidation() { assertTrue(RingRecovery.validEmail(" driver+test@example.com "));assertFalse(RingRecovery.validEmail("driver"));assertFalse(RingRecovery.validEmail("a b@example.com")) }
    @Test fun matchingPasswordAccepted() { assertTrue(RingRecovery.validPassword("12345678","12345678")) }
    @Test fun mismatchRejected() { assertFalse(RingRecovery.validPassword("12345678","abcdefgh")) }
    @Test fun passwordBoundaries() {
        assertFalse(RingRecovery.validPassword("1234567","1234567"))
        assertTrue(RingRecovery.validPassword("x".repeat(256),"x".repeat(256)))
        assertFalse(RingRecovery.validPassword("x".repeat(257),"x".repeat(257)))
    }
}