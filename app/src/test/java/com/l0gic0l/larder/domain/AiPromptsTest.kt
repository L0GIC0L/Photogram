package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptsTest {
    @Test fun parsesFencedReplyAndKeepsOrderByIndex() {
        val reply = """
            Sure! ```json
            [{"i":2,"name":"Paper Towels","brand":"Bounty","category":"PAPER","storage":"NONE"},
             {"i":1,"name":"Whole Milk 1 gal","brand":"Great Value","category":"DAIRY","storage":"FRIDGE"}]
            ```
        """.trimIndent()
        val r = AiPrompts.parseClassify(reply, 3)
        assertEquals("Whole Milk 1 gal", r[0]?.name)
        assertEquals("PAPER", r[1]?.category)
        assertNull(r[2])
    }

    @Test fun garbageGivesEmptyList() {
        assertTrue(AiPrompts.parseClassify("no json here", 2).isEmpty())
        assertTrue(AiPrompts.parseClassify("[{broken", 2).isEmpty())
    }

    @Test fun promptListsEveryLineAndCategory() {
        val p = AiPrompts.classifyPrompt("Aldi", listOf("SN ORG HUMMUS", "AA BATT 8PK"))
        assertTrue(p.contains("1. SN ORG HUMMUS") && p.contains("2. AA BATT 8PK"))
        Category.entries.forEach { assertTrue(p.contains(it.name)) }
    }
}
