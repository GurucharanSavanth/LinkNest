package com.linknest.core.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PublicWebClientTest {
    private val body = ByteArray(20_000) { it.toByte() }

    private fun read(maxBytes: Int, truncate: Boolean) =
        runBlocking { body.inputStream().readUpTo(maxBytes, truncate) }

    @Test
    fun readUpTo_truncatesOnlyWhenAsked() {
        assertArrayEquals(body, read(body.size, truncate = false))
        assertArrayEquals(body, read(body.size, truncate = true))
        assertArrayEquals(body.copyOf(body.size - 1), read(body.size - 1, truncate = true))
        assertThrows(IllegalArgumentException::class.java) { read(body.size - 1, truncate = false) }
        assertArrayEquals(ByteArray(0), read(0, truncate = false))
    }
}
