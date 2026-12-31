package local.wetype.couiglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateAppearanceTest {
    @Test fun collapsedWordsReserveSpaceForEveryCharacterAndNeverShrinkTheirTarget() {
        for (width in listOf(44, 59, 100, 233, 750)) {
            for (percent in 50..150) {
                val result = CandidateAppearance.measuredWidth(width, percent)
                assertTrue(result >= width)
                assertTrue(result * 100 >= width * percent)
                if (percent <= 100) assertEquals(width, result)
                else assertTrue((result - 1) * 100 < width * percent)
            }
        }
        assertEquals(0, CandidateAppearance.measuredWidth(0, 150))
        assertEquals(110, CandidateAppearance.measuredWidth(100, 110))
    }

    @Test fun shortEntriesScaleAndMergedWordsFitTheirNativeGridSpan() {
        assertEquals(.5f, CandidateAppearance.rowScale(50, 48f, 150f), 0f)
        assertEquals(1.5f, CandidateAppearance.rowScale(150, 48f, 150f), 0f)
        assertEquals(1.5f, CandidateAppearance.rowScale(150, 92f, 150f), 0f)
        assertEquals(1.25f, CandidateAppearance.rowScale(150, 200f, 250f), 0f)
        assertEquals(1f, CandidateAppearance.rowScale(150, 600f, 598f), 0f)
        assertEquals(1f, CandidateAppearance.rowScale(100, 0f, 0f), 0f)
    }

    @Test fun actionsHaveSeparateStableKeysAndNoCandidateIsAReplacementTarget() {
        val known = mapOf(
            0x7f0904ff to "candidate_expand", 0x7f0903bf to "candidate_collapse",
            0x7f0900d9 to "candidate_delete", 0x7f0905f7 to "candidate_stroke",
        )
        known.forEach { (id, expected) -> assertEquals(expected, CandidateAppearance.fixedId(id)) }
        for (name in known.values + listOf("candidate_next", "candidate_pinyin")) {
            assertTrue(name, name in BoardAppearance.ids)
        }
        for (id in listOf(0x7f090072, 0x7f090073, 0x7f0900fa, 0x7f09049e, 0x7f0904af)) {
            assertNull(CandidateAppearance.fixedId(id))
        }
    }

    @Test fun strippedOrRenumberedCandidateTextDoesNotStyleSourceOrOrderLabels() {
        val ids = HostResources.bind { _, name -> if (name == "candidate_item_text") 0x7f090901 else 0 }
        assertEquals(0x7f0900fa, ids.reference(0x7f090901))
        assertEquals(-1, ids.reference(0x7f0900fa))
        assertEquals(-1, ids.reference(0x7f0900f9))
    }
}
