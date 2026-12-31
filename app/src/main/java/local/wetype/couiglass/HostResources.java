package local.wetype.couiglass;

import android.content.res.Resources;
import android.view.View;

import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.ToIntBiFunction;

/** Maps the module's reference IDs to verified host resource symbols, even after renumbering. */
final class HostResources {
    private static final String PACKAGE = "com.tencent.wetype";
    private static final String HOST = PACKAGE + ".plugin.hld.";
    // Reference ID, followed by the original field name in the host's R class.
    private static final String SYMBOLS = """
            7f090072 alternative_item_root
            7f090073 alternative_py_item_root
            7f09008c associate_container_rv
            7f090097 back_btn
            7f0900a8 below_bg_fl
            7f0900a9 below_view
            7f0900d9 button_ikb
            7f0900e7 candidate_container
            7f0900f3 candidate_item_container_rl
            7f0900fa candidate_item_text
            7f0900fe candidate_normal_container_rl
            7f090108 candidate_type_tab_container
            7f09012d clipboard_action_add_container
            7f090130 clipboard_action_bomb_container
            7f090133 clipboard_action_container
            7f090134 clipboard_action_delete
            7f090135 clipboard_action_delete_confirm
            7f090139 clipboard_container_icon
            7f09013b clipboard_content_tv
            7f090144 clipboard_item_container
            7f090145 clipboard_item_container_fold_bottom_part1
            7f090146 clipboard_item_container_fold_bottom_part2
            7f090148 clipboard_key_information_rv
            7f090149 clipboard_more_btn
            7f09014a clipboard_scroll_view
            7f090151 close_candidate_iv
            7f09017c custom2_btn
            7f09017f custom_btn
            7f090184 custom_phrase_action_container
            7f090185 custom_phrase_action_delete
            7f090186 custom_phrase_action_delete_confirm
            7f09018a custom_phrase_action_edit
            7f09018c custom_phrase_action_top
            7f090192 custom_phrase_content_tv
            7f09019d custom_phrase_input_code_tv
            7f09019e custom_phrase_item_line1
            7f09019f custom_phrase_more_btn
            7f0901a0 custom_phrase_scroll_view
            7f0901aa custom_tool_line1
            7f0901ab custom_tool_line2
            7f0901ad custom_tool_setting_base_grid_view_container
            7f0901ae custom_tool_setting_base_grid_view_inner_container
            7f0901af custom_tool_setting_base_grid_view_out_container
            7f0901b0 custom_toolbar_edit_mode_complete_image_container_view
            7f0901b1 custom_toolbar_edit_mode_complete_image_view
            7f0901b3 custom_toolbar_hide_keyboard_fixed_view
            7f0901b7 custom_toolbar_index_container_ll
            7f0901b8 custom_toolbar_item_container_for_recent_use_item
            7f0901b9 custom_toolbar_item_container_view
            7f0901bd custom_toolbar_item_inter_container_view
            7f0901bf custom_toolbar_item_reduce_container_view
            7f0901c2 custom_toolbar_recyclerview
            7f09020a emoji_item_container_rl
            7f09020d emoji_quick_check_normal
            7f09027a hw_symbol_key_list
            7f0902d1 key_information_container_fl
            7f0902d2 key_information_content_tv
            7f090291 ime_click_emoji
            7f090292 ime_click_keyboard_choose
            7f09029c ime_settings_item_list
            7f0902a5 input_center_view
            7f090317 line1
            7f090318 line2
            7f090325 ll_stroke_item
            7f090329 logo_container_rl
            7f09032a logo_iv
            7f0903bf pack_up_iv
            7f0903c0 pack_up_ll
            7f0903d7 plus_left
            7f09043e right_container_ll
            7f09046b s10_custom_emoji
            7f09046c s10_item_custom_toolbar
            7f09046d s10_item_debug
            7f09046e s10_item_fan
            7f09046f s10_item_file_transfer
            7f090470 s10_item_floating_keyboard
            7f090471 s10_item_fuzzy_pinyin
            7f090472 s10_item_height_adjust
            7f090473 s10_item_keyboard_setting
            7f090474 s10_item_more_setting
            7f090475 s10_item_pc
            7f090476 s10_item_single_hand
            7f090477 s10_item_upgrade
            7f090478 s10_item_voice_setting
            7f090479 s10_item_volume_vibrate
            7f09047a s10_keyboard_management
            7f09047b s10_plus_clip_board
            7f09047c s10_plus_correction
            7f09047d s10_plus_custom_phrase
            7f09047e s10_plus_emoji
            7f09047f s10_plus_font
            7f090480 s10_plus_handwrite_find_word
            7f090481 s10_plus_help_and_feedback
            7f090482 s10_plus_inspiration
            7f090483 s10_plus_open
            7f090484 s10_plus_quick_send
            7f090485 s10_plus_request_ai
            7f090486 s10_plus_smart_spelling
            7f090487 s10_plus_text_polish
            7f090488 s10_plus_translating_while_writing
            7f090489 s10_plus_voice_input
            7f09048a s10_plus_voice_recorder
            7f09048b s10_setting_container
            7f09048c s10_setting_custom_toolbar_item_icon
            7f09048d s10_setting_custom_toolbar_item_icon_bg
            7f09048e s10_setting_custom_toolbar_item_text
            7f090492 s10_setting_item_text
            7f090494 s10_text_to_image
            7f090497 s11_emoji_type_container
            7f090498 s4_symbol_key_container
            7f09049a s5_symbol_type_container
            7f09049b s6_alternative_container
            7f09049c s6_alternative_pinyin_container
            7f09049d s6_alternative_word_container
            7f09049e s6_grid_key_text
            7f0904af scroll_container_rv
            7f0904e7 setting_back_fl
            7f0904e9 setting_base_grid_view_bg
            7f0904ea setting_base_grid_view_container
            7f0904f6 setting_index_container_ll
            7f0904fe setting_toolbar_recyclerview
            7f0904ff shape_iv
            7f09053b strike_container_rl
            7f09053c strike_inner_container_hs
            7f09053e stroke_divider_1
            7f09053f stroke_divider_2
            7f090540 stroke_divider_3
            7f090541 stroke_divider_4
            7f090542 stroke_divider_5
            7f090543 stroke_divider_6
            7f090544 stroke_expand_divider
            7f090545 stroke_filter_container
            7f090552 symbol_keys_item_tv
            7f090553 symbol_root
            7f090554 symbol_type_imageview
            7f090558 t15_clipboard_list
            7f090559 t15_custom_phrase_list
            7f09055e t9_symbol_key_list
            7f090562 tab_container
            7f0905f2 tv_stroke_1
            7f0905f3 tv_stroke_2
            7f0905f4 tv_stroke_3
            7f0905f5 tv_stroke_4
            7f0905f6 tv_stroke_5
            7f0905f7 tv_stroke_expand
            7f09061f upper_view
            7f090627 vertical_line_iv
            7f110021 alternative_words_stroke_filter_header
            """;
    private static volatile Bindings active = new Bindings(Map.of(), Map.of());

    static int install(ClassLoader loader, Resources resources) {
        Class<?>[] ids = resourceClasses(loader, "id", "s");
        Class<?>[] strings = resourceClasses(loader, "string", "w");
        Bindings bindings = bind((type, symbol) -> {
            int id = resources.getIdentifier(symbol, type, PACKAGE);
            if (matches(resources, id, type)) return id;
            // The APK resource table can strip names; its generated R fields can still have them.
            for (Class<?> owner : "id".equals(type) ? ids : strings) {
                if (owner == null) continue;
                try {
                    var field = owner.getField(symbol);
                    if (field.getType() != int.class || !Modifier.isStatic(field.getModifiers())) continue;
                    id = field.getInt(null);
                    if (matches(resources, id, type)) return id;
                } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
                    // An unresolved feature keeps the corresponding native view untouched.
                }
            }
            return 0;
        });
        active = bindings;
        return bindings.byReference.size();
    }

    private static Class<?>[] resourceClasses(ClassLoader loader, String type, String obfuscated) {
        return new Class<?>[] {
                load(HOST + "R$" + type, loader), load(PACKAGE + ".R$" + type, loader), load(HOST + obfuscated, loader)
        };
    }

    private static Class<?> load(String name, ClassLoader loader) {
        try { return Class.forName(name, false, loader); }
        catch (ClassNotFoundException | SecurityException | LinkageError ignored) { return null; }
    }

    private static boolean matches(Resources resources, int id, String type) {
        if (id <= 0) return false;
        try {
            return PACKAGE.equals(resources.getResourcePackageName(id)) && type.equals(resources.getResourceTypeName(id));
        } catch (Resources.NotFoundException ignored) {
            return false;
        }
    }

    static Bindings bind(ToIntBiFunction<String, String> lookup) {
        Map<Integer, Integer> byReference = new HashMap<>();
        Map<Integer, Integer> byHost = new HashMap<>();
        var ambiguous = new HashSet<Integer>();
        for (String row : SYMBOLS.split("\n")) {
            int split = row.indexOf(' ');
            int reference = Integer.parseUnsignedInt(row.substring(0, split), 16);
            String type = (reference >>> 16 & 0xff) == 0x11 ? "string" : "id";
            int id = lookup.applyAsInt(type, row.substring(split + 1));
            if (id <= 0) continue;
            byReference.put(reference, id);
            if (byHost.put(id, reference) != null) ambiguous.add(id);
        }
        byReference.values().removeAll(ambiguous);
        byHost.keySet().removeAll(ambiguous);
        return new Bindings(Map.copyOf(byReference), Map.copyOf(byHost));
    }

    static int hostId(View view) { return referenceId(view.getId()); }
    static int referenceId(int id) { return active.reference(id); }
    static int resourceId(int reference) { return active.resource(reference); }

    static View find(View root, int reference) {
        int id = resourceId(reference);
        return id == 0 ? null : root.findViewById(id);
    }

    record Bindings(Map<Integer, Integer> byReference, Map<Integer, Integer> byHost) {
        int resource(int reference) { return byReference.getOrDefault(reference, 0); }
        int reference(int id) { return byHost.getOrDefault(id, View.NO_ID); }
    }
}
