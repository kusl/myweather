package com.kusl.myweather.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentRulesTest {

    @Test
    fun `the default is valid and gives NWS somewhere to reach us`() {
        assertNull(UserAgentRules.problem(UserAgentProvider.DEFAULT))
        assertTrue(UserAgentRules.hasContact(UserAgentProvider.DEFAULT))
        assertEquals(UserAgentProvider.DEFAULT, UserAgentProvider().current())
    }

    @Test
    fun `explains what is wrong`() {
        assertEquals(UserAgentProblem.Blank, UserAgentRules.problem("  "))
        assertEquals(UserAgentProblem.TooLong, UserAgentRules.problem("x".repeat(201)))
        assertEquals(UserAgentProblem.UnsupportedCharacters, UserAgentRules.problem("MyWeather \u2603"))
        assertEquals(UserAgentProblem.UnsupportedCharacters, UserAgentRules.problem("MyWeather\nHost: example.org"))
    }

    @Test
    fun `values that would break a request fall back to the default`() {
        assertEquals(UserAgentProvider.DEFAULT, UserAgentRules.sanitize("MyWeather \u2603"))
        assertEquals(UserAgentProvider.DEFAULT, UserAgentRules.sanitize("MyWeather/1.0 (set-your-contact@example.com)"))
        assertEquals("Mine/1.0 (me@example.org)", UserAgentRules.sanitize("  Mine/1.0 (me@example.org) "))
    }

    @Test
    fun `recognises a contact`() {
        assertTrue(UserAgentRules.hasContact("Mine (me@example.org)"))
        assertTrue(UserAgentRules.hasContact("Mine (+https://example.org)"))
        assertFalse(UserAgentRules.hasContact("Mine/1.0"))
    }
}
