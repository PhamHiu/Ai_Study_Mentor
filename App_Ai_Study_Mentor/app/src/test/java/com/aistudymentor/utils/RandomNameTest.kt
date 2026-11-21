package com.aistudymentor.utils

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class RandomNameTest {
    @Test fun nameHasFiveLettersCapitalizedAndPronounceable() {
        val random = Random(42)
        repeat(200) {
            val name = RandomName.generate(random)
            assertEquals(name, RandomName.LENGTH, name.length)
            assertTrue(name, name.first().isUpperCase())
            assertTrue(name, name.drop(1).all { it.isLowerCase() })
            // Phụ âm – nguyên âm xen kẽ, kết thúc bằng âm êm
            assertTrue(name, name.lowercase().matches(Regex("[bdghklmnprstv][aeiou][bdghklmnprstv][aeiou][nmlr]")))
        }
    }

    @Test fun sameSeedGivesSameNameAndNamesVary() {
        assertEquals(RandomName.generate(Random(7)), RandomName.generate(Random(7)))
        val random = Random(1)
        assertTrue((1..50).map { RandomName.generate(random) }.toSet().size > 1)
    }
}
