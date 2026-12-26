package com.crawlcipher.wrapper

import org.junit.Assert.assertEquals
import org.junit.Test

class RuntimeDebugLogTest {
    @Test
    fun keepsOnlyTheMostRecentEntries() {
        val log = RuntimeDebugLog(maxEntries = 2)
        log.add("a", "1")
        log.add("b", "2")
        log.add("c", "3")

        val lines = log.dump().lineSequence().toList()
        assertEquals(2, lines.size)
        assertEquals(true, lines[0].endsWith("[b] 2"))
        assertEquals(true, lines[1].endsWith("[c] 3"))
    }
}
