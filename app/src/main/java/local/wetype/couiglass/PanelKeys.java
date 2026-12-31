package local.wetype.couiglass;

import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.WeakHashMap;

/** Stable identities for the native buttons outside WeType's self-drawn key grids. */
final class PanelKeys {
    private static final String HOST = "com.tencent.wetype.plugin.hld.";
    private static final String SETTINGS = HOST + "view.settingkeyboard.";
    private static final WeakHashMap<View, String> actions = new WeakHashMap<>();
    private static final WeakHashMap<Object, Integer> bits = new WeakHashMap<>();
    private static Method valueBit;
    static final Object TRAY_NEXT = new Object();
    static final Object TRAY_SYMBOLS = new Object();

    static void install(WeTypeModule module, ClassLoader loader) throws ReflectiveOperationException {
        // The settings bar uses its own adapter. Its 1 and 16 are unrelated to the main
        // toolbar's voice and handwriting buttons, even though both use the same layout.
        Class<?> holder = Class.forName(HOST + "toolbar.r", false, loader);
        Class<?> source = Class.forName(HOST + "toolbar.j", false, loader);
        var item = holder.getField("itemView");
        Method bind = DrawHooks.method(holder, "b", void.class, int.class, source, int.class, int.class, Object.class);
        module.intercept(bind, chain -> {
            Object result = chain.proceed();
            View face = HostResources.find((View) item.get(chain.getThisObject()), KeyboardStyle.TOOLBAR_ITEM);
            if (face != null) {
                String id = settingAction((int) chain.getArg(0));
                if (id == null) actions.remove(face);
                else actions.put(face, id);
                face.invalidate();
            }
            return result;
        });
        // Both chooser and editor bind an immutable SettingItemConfig to the root view.
        // Reading this once per config also handles a selected Wubi/Double Pinyin plan
        // whose displayed label changes to the user's current scheme.
        valueBit = DrawHooks.method(Class.forName(SETTINGS + "a", false, loader), "c", int.class);
    }

    static String id(View view) {
        if (view == null) return null;
        int reference = HostResources.hostId(view);
        if (reference == KeyboardStyle.TOOLBAR_ITEM) return actions.get(view);
        if (reference == 0x7f090292) {
            String name = view.getClass().getName();
            boolean chooser = name.equals(SETTINGS + "S10SettingItemView");
            if (!chooser && !name.equals(SETTINGS + "c")) return null;
            int bit = bitOf(view.getTag());
            String id = chooser ? chooser(bit) : editor(bit);
            if (id != null) return id;
            // Never infer a key from a candidate, a clipboard entry or user-entered text.
            View label = HostResources.find(view, chooser ? 0x7f090492 : 0x7f09048e);
            return label instanceof TextView text ? BoardPages.cardId(text.getText()) : null;
        }
        if (reference == View.NO_ID) {
            Object tag = view.getTag();
            if (tag == TRAY_NEXT) return "tray_next";
            if (tag == TRAY_SYMBOLS) return "tray_symbols";
            // The clipboard cleanup header is built with generated IDs in 60201.
            if (view instanceof FrameLayout frame && frame.getChildCount() == 1 &&
                    frame.getChildAt(0) instanceof ImageView && frame.getParent() instanceof View row &&
                    row.getParent() instanceof View panel &&
                    panel.getClass().getName().equals(HOST + "keyboard.S29ClipboardCleanRecordKeyboard")) {
                return "panel_back";
            }
        }
        return fixed(reference);
    }

    private static int bitOf(Object config) {
        Method read = valueBit;
        if (read == null || !read.getDeclaringClass().isInstance(config)) return 0;
        Integer known = bits.get(config);
        if (known != null) return known;
        int bit;
        try {
            bit = (int) read.invoke(config);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            bit = 0;
        }
        bits.put(config, bit);
        return bit;
    }

    static String settingAction(int bit) {
        return switch (bit) {
            case 1 -> "tool_settings";
            case 16 -> "air_send";
            default -> null;
        };
    }

    static String chooser(int bit) {
        return switch (bit) {
            case 1 -> "choose_t9";
            case 2 -> "choose_full";
            case 4 -> "choose_hand";
            case 8 -> "choose_stroke";
            case 16 -> "choose_wubi";
            case 32 -> "choose_double";
            case 64 -> "choose_manage";
            default -> null;
        };
    }

    static String editor(int bit) {
        return switch (bit) {
            case 1 -> "tool_voice";
            case 2 -> "tool_emoji";
            case 4 -> "tool_clipboard";
            case 8 -> "tool_phrase";
            case 16 -> "tool_hand";
            case 32 -> "tool_translate";
            case 64 -> "tool_hide";
            case 128 -> "tool_float";
            case 512 -> "tool_traditional";
            case 1024 -> "tool_mini";
            case 2048 -> "tool_correct";
            case 32768 -> "tool_keyboard";
            case 65536 -> "tool_onehand";
            case 131072 -> "tool_express";
            case 1048576 -> "tool_ai";
            case 2097152 -> "tool_font";
            case 16777216 -> "tool_sticker";
            case 33554432 -> "tool_image";
            case 67108864 -> "tool_tidy";
            case 536870912 -> "air_send";
            case 1073741824 -> "tool_recent";
            case 1073741825 -> "tool_mic";
            case Integer.MIN_VALUE -> "tool_record";
            default -> null;
        };
    }

    static String fixed(int reference) {
        return switch (reference) {
            case 0x7f090097, 0x7f0904e7 -> "panel_back";
            case KeyboardStyle.CLIPBOARD_ENTRY, KeyboardStyle.CLIPBOARD_FOLD_BACK,
                 KeyboardStyle.CLIPBOARD_FOLD_FRONT -> "clip_row";
            case KeyboardStyle.PHRASE_ENTRY -> "phrase_row";
            case 0x7f0902d1 -> "clip_keyword";
            case 0x7f09012d -> "clip_add";
            case 0x7f090130 -> "clip_split";
            case 0x7f090134 -> "clip_remove";
            case 0x7f090135 -> "clip_confirm";
            case 0x7f090185 -> "phrase_remove";
            case 0x7f090186 -> "phrase_confirm";
            case 0x7f09018a -> "phrase_edit";
            case 0x7f09018c -> "phrase_pin";
            case ExpandedCandidates.WORD_ITEM -> "candidate_cells";
            case 0x7f090151 -> "candidate_close";
            case 0x7f09017c -> "clip_delete";
            case 0x7f09017f -> "clip_more";
            case 0x7f0901b0, 0x7f0901b1 -> "editor_done";
            case 0x7f09020d -> "emoji_more";
            case 0x7f09046b -> "tool_sticker";
            case 0x7f09046c -> "tool_edit";
            case 0x7f09046e -> "tool_traditional";
            case 0x7f09046f -> "air_send";
            case 0x7f090470 -> "tool_float";
            case 0x7f090472 -> "tool_resize";
            case 0x7f090474 -> "tool_settings";
            case 0x7f090476 -> "tool_onehand";
            case 0x7f09047a -> "tool_keyboard";
            case 0x7f09047b -> "tool_clipboard";
            case 0x7f09047c -> "tool_correct";
            case 0x7f09047d -> "tool_phrase";
            case 0x7f09047e -> "tool_emoji";
            case 0x7f09047f -> "tool_font";
            case 0x7f090480 -> "tool_hand";
            case 0x7f090482 -> "tool_express";
            case 0x7f090484 -> "tool_mini";
            case 0x7f090485 -> "tool_ai";
            case 0x7f090487 -> "tool_tidy";
            case 0x7f090488 -> "tool_translate";
            case 0x7f090489 -> "tool_voice";
            case 0x7f09048a -> "tool_record";
            case 0x7f090494 -> "tool_image";
            default -> null;
        };
    }
}
