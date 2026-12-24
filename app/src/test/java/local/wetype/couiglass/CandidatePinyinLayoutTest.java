package local.wetype.couiglass;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class CandidatePinyinLayoutTest {
    @Test public void alignsWithTheNativeCandidateColumnInBothScreenModes() {
        assertEquals(36, CandidatePinyinLayout.candidateColumn(36, 3, 3f));
        assertEquals(58, CandidatePinyinLayout.candidateColumn(36, 22, 3f));
        assertEquals(27, CandidatePinyinLayout.candidateColumn(27, 2, 3f));
        assertEquals(32, CandidatePinyinLayout.candidateColumn(0, -1, 2.625f));
        assertEquals(36, CandidatePinyinLayout.candidateColumn(36, -1, 3f));
        assertEquals(23, CandidatePinyinLayout.alignedInset(540, 0, 0, 13, 36, 60f, 8f));
        assertEquals(20, CandidatePinyinLayout.alignedInset(400, 0, 0, 38, 58, 60f, 8f));
    }

    @Test public void movesFartherInOnlyWhenTheActualGlyphTopNeedsIt() {
        assertEquals(60, CandidatePinyinLayout.cornerStart(60f, 0f));
        assertEquals(31, CandidatePinyinLayout.cornerStart(60f, 8f));
        assertEquals(0, CandidatePinyinLayout.cornerStart(60f, 60f));
        assertEquals(33, CandidatePinyinLayout.alignedInset(540, 0, 0, 13, 36, 60f, 2f));
    }

    @Test public void preservesTheViewportWhenTheRowHasLessRoom() {
        assertEquals(22, CandidatePinyinLayout.alignedInset(45, 0, 0, 13, 36, 60f, 8f));
        assertEquals(10, CandidatePinyinLayout.alignedInset(45, 35, 0, 13, 36, 60f, 8f));
        assertEquals(0, CandidatePinyinLayout.alignedInset(-5, 0, 0, 13, 36, 60f, 8f));
    }

    @Test public void resolvesRenumberedNativeCandidateViews() {
        var bindings = HostResources.bind((type, name) -> switch (type + ":" + name) {
            case "id:associate_container_rv" -> 0x7f090907;
            case "id:strike_container_rl" -> 0x7f090908;
            case "id:strike_inner_container_hs" -> 0x7f090909;
            default -> 0;
        });
        assertEquals(0x7f090907, bindings.resource(CandidatePinyinLayout.CANDIDATE_LIST));
        assertEquals(0x7f090908, bindings.resource(CandidatePinyinLayout.COMPOSITION_ROW));
        assertEquals(0x7f090909, bindings.resource(CandidatePinyinLayout.COMPOSITION_VIEWPORT));
    }
}
