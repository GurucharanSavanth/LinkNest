package com.linknest.core.data.usecase

import com.linknest.core.network.UrlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HandleIncomingShareUseCaseTest {
    private val useCase = HandleIncomingShareUseCase(UrlNormalizer())

    @Test
    fun extractsUrlFromNormalShare() {
        val result = useCase.invoke("Check this out: https://example.com/article")
        assertTrue(result.isSuccess)
        assertEquals("https://example.com/article", result.getOrThrow().normalizedUrl)
    }

    @Test
    fun boundsHugeSharedTextWithoutHanging() {
        // URL near the front, then ~2 MiB of filler. The scan is length-bounded, so this returns
        // promptly and still finds the URL instead of scanning megabytes on the caller's thread.
        val huge = "See https://example.com/x " + "lorem ipsum ".repeat(180_000)
        val result = useCase.invoke(huge)
        assertTrue(result.isSuccess)
        assertEquals("https://example.com/x", result.getOrThrow().normalizedUrl)
    }

    @Test(timeout = 5_000)
    fun longRunsWithoutSpaces_doNotHang() {
        for (run in listOf("a-", "1.2.3.", "word.")) useCase.invoke(run.repeat(65_536 / run.length))
    }

    @Test
    fun keepsPairedParenthesesAndPrefersRealAddresses() {
        val cases = mapOf(
            "See https://en.wikipedia.org/wiki/Mercury_(planet)" to "https://en.wikipedia.org/wiki/Mercury_(planet)",
            "(https://example.com/a)" to "https://example.com/a",
            "[t](https://e.com/a_(b))" to "https://e.com/a_(b)",
            "Files: ftp://192.168.1.10/media and more" to "ftp://192.168.1.10/media",
            "Router http://192.168.0.1/" to "http://192.168.0.1/",
            "report.final.version.document.pdf https://t.co/abc" to "https://t.co/abc",
        )
        for ((shared, expected) in cases) assertEquals(expected, useCase.invoke(shared).getOrThrow().normalizedUrl)
    }

    @Test
    fun blankShareFails() {
        assertTrue(useCase.invoke("   ").isFailure)
    }
}
