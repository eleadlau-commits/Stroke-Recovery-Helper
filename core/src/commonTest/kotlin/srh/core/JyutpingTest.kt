package srh.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JyutpingTest {
    @Test fun parsesCommonSyllables() {
        assertEquals(Syl("p", "i", "ng", 4), Jyutping.syllable("ping4"))
        assertEquals(Syl("gw", "o", "", 2), Jyutping.syllable("gwo2"))
        assertEquals(Syl("c", "aa", "", 2), Jyutping.syllable("caa2"))
        assertEquals(Syl("s", "eo", "i", 2), Jyutping.syllable("seoi2"))
        assertEquals(Syl("z", "yu", "", 1), Jyutping.syllable("zyu1"))
        assertEquals(Syl("j", "yu", "", 4), Jyutping.syllable("jyu4"))
        assertEquals(Syl("h", "oe", "ng", 1), Jyutping.syllable("hoeng1"))
        assertEquals(Syl("", "ng", "", 5), Jyutping.syllable("ng5"))
        assertEquals(Syl("", "m", "", 4), Jyutping.syllable("m4"))
        assertEquals(Syl("ng", "o", "", 5), Jyutping.syllable("ngo5"))
    }

    @Test fun rejectsInvalid() {
        assertNull(Jyutping.syllable("ping"))
        assertNull(Jyutping.syllable("ping7"))
        assertNull(Jyutping.syllable("xyz3"))
        assertNull(Jyutping.parse("ping4 gwo"))
        assertNotNull(Jyutping.parse("ping4gwo2"))
    }

    @Test fun toneOnlyAndLazy() {
        val a = Jyutping.parse("maa1")!!; val b = Jyutping.parse("maa5")!!
        assertTrue(Jyutping.toneOnly(a, b))
        assertTrue(Jyutping.lazyEquivalent(Jyutping.parse("ngo5")!!, Jyutping.parse("o5")!!))
        assertTrue(Jyutping.lazyEquivalent(Jyutping.parse("nei5")!!, Jyutping.parse("lei5")!!))
        assertTrue(!Jyutping.lazyEquivalent(a, b))
    }

    @Test fun similarityIsSymmetricAndBounded() {
        val x = Jyutping.parse("fo2 ce1")!!; val y = Jyutping.parse("hei3 ce1")!!
        assertEquals(Jyutping.sim(x, y), Jyutping.sim(y, x), 1e-9)
        assertEquals(1.0, Jyutping.sim(x, x), 1e-9)
        assertTrue(Jyutping.sim(x, y) in 0.0..1.0)
    }
}
