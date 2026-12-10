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
        val m = setOf(2 to 5, 4 to 6)
        fun v(r: String, t: String) = Jyutping.variantOf(Jyutping.parse(r)!!, Jyutping.parse(t)!!, m)
        assertTrue(v("o5", "ngo5") && v("lei5", "nei5"))           // colloquial form of the target is accepted
        assertTrue(!v("ngo5", "o5") && !v("nei5", "lei5"))          // but not the other way round
        assertTrue(v("maa2", "maa5") && v("caa6", "caa4"))          // merged tone pairs
        assertTrue(!v("maa1", "maa5") && !Jyutping.variantOf(a, b, m))
    }

    @Test fun similarityIsSymmetricAndBounded() {
        val x = Jyutping.parse("fo2 ce1")!!; val y = Jyutping.parse("hei3 ce1")!!
        assertEquals(Jyutping.sim(x, y), Jyutping.sim(y, x), 1e-9)
        assertEquals(1.0, Jyutping.sim(x, x), 1e-9)
        assertTrue(Jyutping.sim(x, y) in 0.0..1.0)
    }
}
