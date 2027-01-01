package com.linknest.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlHealthMonitorTest {
    @Test
    fun samePage_ignoresOnlyWwwTrailingSlashFragmentAndEncoding() {
        assertTrue(samePage("https://example.com", "https://www.example.com/"))
        assertTrue(samePage("https://www.example.com/a/", "https://example.com/a"))
        assertTrue(samePage("https://example.com/a?q=1#part", "https://example.com/a?q=1"))
        assertTrue(samePage("https://example.com/a b", "https://example.com/a%20b"))

        assertFalse(samePage("https://example.com/a", "https://example.com/"))
        assertFalse(samePage("https://example.com/a?q=1", "https://example.com/a?q=2"))
        assertFalse(samePage("https://example.com/a", "https://login.example.com/a"))
        assertFalse(samePage("not a url", "not a url"))
    }
}
