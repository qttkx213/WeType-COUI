package local.wetype.couiglass;

import java.lang.reflect.Method;

/** Apply the host's own palette in :hld so that candidates, labels and icons change together.
 * Keep track of the last native selection even while an override is active. No host setting is written. */
final class KeyboardTheme {
    private final Object manager;
    private final Method apply;
    private int requested;
    private int override;

    KeyboardTheme(WeTypeModule module, Class<?> skin) throws ReflectiveOperationException {
        Method get = skin.getDeclaredMethod("c");
        Class<?> type = get.getReturnType();
        // 60201: SKIN_WHITE = 1, SKIN_DARK = 2. Do not guess on another skin API.
        if (!"Kb.o".equals(type.getName())) throw new NoSuchMethodException("Unknown skin manager");
        manager = get.invoke(null);
        apply = DrawHooks.method(type, "i", void.class, int.class);
        requested = (int) DrawHooks.method(type, "r", int.class).invoke(manager);
        module.intercept(apply, chain -> {
            int index = (int) chain.getArg(0);
            if (chain.getThisObject() != manager || (index != 1 && index != 2)) return chain.proceed();
            requested = index;
            return override == 0 || override == index ? chain.proceed() : chain.proceed(new Object[]{override});
        });
    }

    void update(WeTypeModule module, int theme) {
        if (override == theme) return;
        override = theme;
        if (requested != 1 && requested != 2) return; // First native skin dispatch will pick it up.
        try {
            // Go through the same dispatch as a native theme change, including the hook above.
            apply.invoke(manager, requested);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            override = 0;
            module.warn("Unable to change the keyboard palette", failure);
        }
    }
}
