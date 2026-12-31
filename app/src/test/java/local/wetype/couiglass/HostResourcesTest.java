package local.wetype.couiglass;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HostResourcesTest {
    @Test public void bindsRenumberedIdsByOriginalSymbolAndType() {
        int movedKeyboard = 0x7f090900;
        int movedTitle = 0x7f110902;
        var ids = HostResources.bind((type, name) -> switch (type + ":" + name) {
            case "id:below_view" -> movedKeyboard;
            case "string:alternative_words_stroke_filter_header" -> movedTitle;
            default -> 0;
        });
        assertEquals(movedKeyboard, ids.resource(0x7f0900a9));
        assertEquals(0x7f0900a9, ids.reference(movedKeyboard));
        assertEquals(movedTitle, ids.resource(0x7f110021));
        assertEquals(0, ids.resource(0x7f0900a8));
        assertEquals(-1, ids.reference(0x7f0900a9));
    }

    @Test public void distinguishesEmojiCellsFromCategoriesWhenIdsMove() {
        int movedCell = 0x7f090900;
        int movedCategory = 0x7f090901;
        var ids = HostResources.bind((type, name) -> switch (type + ":" + name) {
            case "id:ime_click_emoji" -> movedCell;
            case "id:emoji_item_container_rl" -> movedCategory;
            default -> 0;
        });
        assertEquals(0x7f090291, ids.reference(movedCell));
        assertEquals(0x7f09020a, ids.reference(movedCategory));
    }

    @Test public void distinguishesToolbarFaceFromSharedMinusContainer() {
        var ids = HostResources.bind((type, name) -> switch (name) {
            case "custom_toolbar_item_container_view" -> 0x7f090900;
            case "custom_toolbar_item_reduce_container_view" -> 0x7f090901;
            default -> 0;
        });
        assertEquals(KeyboardStyle.TOOLBAR_ITEM, ids.reference(0x7f090900));
        assertEquals(KeyboardStyle.TOOLBAR_REDUCE_GROUP, ids.reference(0x7f090901));
    }

    @Test public void doesNotBindAmbiguousSymbolsToTheSameView() {
        int collided = 0x7f090900;
        var ids = HostResources.bind((type, name) -> switch (name) {
            case "below_view", "below_bg_fl" -> collided;
            case "input_center_view" -> 0x7f090901;
            default -> 0;
        });
        assertEquals(0, ids.resource(0x7f0900a9));
        assertEquals(0, ids.resource(0x7f0900a8));
        assertEquals(-1, ids.reference(collided));
        assertEquals(0x7f090901, ids.resource(0x7f0902a5));
    }
}
