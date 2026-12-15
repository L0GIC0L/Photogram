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

    @Test fun readsDaysAndSurvivesMissingCommas() {
        // Real reply from the on-device model: no commas between the objects.
        val reply = """[{"i":1,"name":"Pico de Gallo","brand":"","category":"PRODUCE","storage":"FRIDGE","days":7}
{"i":2,"name":"Heavy Cream 16 oz","brand":"","category":"DAIRY","storage":"FRIDGE","days":"21 days"}]"""
        val r = AiPrompts.parseClassify(reply, 2)
        assertEquals(7, r[0]?.days)
        assertEquals(21, r[1]?.days)
    }

    @Test fun implausibleDaysAreIgnored() {
        assertEquals(21, AiPrompts.plausibleDays(21, Storage.FRIDGE))
        assertNull(AiPrompts.plausibleDays(400, Storage.FRIDGE))
        assertNull(AiPrompts.plausibleDays(0, Storage.PANTRY))
        assertNull(AiPrompts.plausibleDays(30, Storage.NONE))
        assertNull(AiPrompts.plausibleDays(null, Storage.FREEZER))
    }
}
