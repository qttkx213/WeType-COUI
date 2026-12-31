package local.wetype.couiglass;

import android.view.View;
import android.widget.ImageView;

import java.lang.reflect.Method;
import java.util.List;
import java.util.WeakHashMap;

/** The toolbar adapter recycles views. Track the bound function, never the visible slot. */
final class ToolbarAppearance {
    private static final String TOOLBAR = "com.tencent.wetype.plugin.hld.toolbar.";
    private static final WeakHashMap<View, String> tools = new WeakHashMap<>();

    static void install(WeTypeModule module, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> holder = Class.forName(TOOLBAR + "m", false, loader);
        Class<?> source = Class.forName(TOOLBAR + "j", false, loader);
        Method bind = DrawHooks.method(holder, "b", void.class, int.class, source, int.class, int.class, Object.class);
        Method image = DrawHooks.method(Class.forName(TOOLBAR + "B", false, loader), "r", ImageView.class);
        module.intercept(bind, chain -> {
            Object result = chain.proceed();
            ImageView icon = (ImageView) image.invoke(chain.getThisObject());
            if (icon != null && icon.getParent() instanceof View face) {
                String id = function((int) chain.getArg(0));
                if (id != null) {
                    tools.put(face, id);
                    tools.put(icon, id);
                } else {
                    tools.remove(face);
                    tools.remove(icon);
                }
                face.invalidate();
                icon.invalidate();
            }
            return result;
        });
    }

    static String id(View view) { return tools.get(view); }

    static String function(int bit) {
        return ToolbarLayout.function(bit);
    }

    // Called only for an explicit settings request. Reading the adapter covers
    // off-screen buttons and reordered rows without relying on recycled children.
    static int[] snapshot(View toolbar) {
        if (toolbar == null) return null;
        try {
            Object adapter = toolbar.getClass().getMethod("getAdapter").invoke(toolbar);
            if (adapter == null || !adapter.getClass().getName().equals(TOOLBAR + "a")) return null;
            Class<?> base = adapter.getClass().getSuperclass();
            Method items = DrawHooks.method(base, "q", List.class);
            Method count = DrawHooks.method(adapter.getClass(), "c", int.class);
            if (!(items.invoke(adapter) instanceof List<?> bits)) return null;
            // The initial empty list has no bind arguments. Don't erase a cached
            // toolbar until the IME actually publishes a configured empty row.
            if (bits.isEmpty() && DrawHooks.method(base, "o", Object.class).invoke(adapter) == null) return null;
            return ToolbarLayout.ordered(bits, (int) count.invoke(adapter) > bits.size());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }
}
