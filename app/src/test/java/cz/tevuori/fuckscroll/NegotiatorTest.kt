package cz.tevuori.fuckscroll

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NegotiatorTest {
    private fun request(
        reason: String,
        minutes: Int = 10,
        attempts: Int = 0,
        grants: Int = 0,
        extra: Int = 0,
        reasons: Set<String> = emptySet(),
    ) = NegotiationRequest(reason, minutes, attempts, grants, extra, reasons)

    @Test
    fun rejectsTooShortReason() {
        assertTrue(Negotiator.evaluate(request("chci")) is NegotiationResult.Rejected)
    }

    @Test
    fun rejectsBoredomReason() {
        assertTrue(Negotiator.evaluate(request("je mi nuda a chci scrollovat")) is NegotiationResult.Rejected)
    }

    @Test
    fun grantsConcreteReason() {
        val result = Negotiator.evaluate(request("Musím odpovědět mámě na zprávu ohledně večeře"))
        assertTrue(result is NegotiationResult.Offer)
        assertEquals(8, (result as NegotiationResult.Offer).minutes)
    }

    @Test
    fun acceptsShortConcreteReason() {
        assertTrue(Negotiator.evaluate(request("Odepsat kamarádovi")) is NegotiationResult.Offer)
    }

    @Test
    fun offersLessAfterPreviousGrants() {
        val reason = "Potřebuju najít adresu restaurace ve skupině"
        val first = Negotiator.evaluate(request(reason, minutes = 30)) as NegotiationResult.Offer
        val third = Negotiator.evaluate(request(reason, minutes = 30, attempts = 3, grants = 2)) as NegotiationResult.Offer
        assertTrue(third.minutes < first.minutes)
        assertTrue(third.waitSeconds > first.waitSeconds)
    }

    @Test
    fun rejectsRepeatedReason() {
        val reason = "Musím odpovědět mámě na zprávu"
        val result = Negotiator.evaluate(request(reason, reasons = setOf(Negotiator.normalize(reason))))
        assertTrue(result is NegotiationResult.Rejected)
    }

    @Test
    fun respectsDailyCap() {
        val reason = "Musím odpovědět mámě na zprávu"
        assertTrue(Negotiator.evaluate(request(reason, extra = 60)) is NegotiationResult.Rejected)
        val result = Negotiator.evaluate(request(reason, extra = 58)) as NegotiationResult.Offer
        assertEquals(2, result.minutes)
    }
}
