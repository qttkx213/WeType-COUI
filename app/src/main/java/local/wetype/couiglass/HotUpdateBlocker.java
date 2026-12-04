package local.wetype.couiglass;

import android.app.Application;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Stops WeType's code hot patches without changing the APK updater or deleting patch files. */
final class HotUpdateBlocker {
    static final String GROUP = "settings";
    static final String KEY = "block_wetype_hot_updates";
    static final boolean DEFAULT_ENABLED = true;
    private static final String PREFIX = "com.tencent.rfix.";

    static void install(WeTypeModule module, ClassLoader loader) throws ReflectiveOperationException {
        Class<?> rfix = Class.forName(PREFIX + "lib.RFix", false, loader);
        Class<?> engine = Class.forName(PREFIX + "loader.RFixLoader", false, loader);
        Class<?> immediate = Class.forName(PREFIX + "loader.RFixLoaderImmediate", false, loader);
        Class<?> result = Class.forName(PREFIX + "loader.entity.RFixLoadResult", false, loader);
        Constructor<?> newResult = result.getConstructor();
        Field status = result.getField("result");
        if (!status.getType().isEnum() || Modifier.isStatic(status.getModifiers())) {
            throw new NoSuchFieldException("RFixLoadResult.result");
        }
        Object disabled = status.getType().getField("LOAD_RESULT_PROCESS_DISABLE").get(null);
        if (!status.getType().isInstance(disabled)) throw new NoSuchFieldException("RFix disabled result");
        Method startup = DrawHooks.method(engine, "tryLoad", result, Application.class, boolean.class);
        Method lazy = DrawHooks.method(engine, "tryLazyLoadPatch", result, Application.class, result);
        Method live = DrawHooks.method(immediate, "tryLoadInternal", void.class);
        Method request = DrawHooks.method(rfix, "requestConfig", void.class);
        if (!Modifier.isStatic(startup.getModifiers()) || !Modifier.isStatic(lazy.getModifiers())
                || !Modifier.isStatic(live.getModifiers()) || Modifier.isStatic(request.getModifiers())) {
            throw new NoSuchMethodException("RFix call shape changed");
        }
        // Return before entering the patch engine: it can clean unused patch files on failure.
        module.intercept(startup, chain -> {
            Object skipped = skippedResult(newResult, status, disabled);
            module.trace("WeType RFix startup load blocked");
            return skipped;
        });
        module.intercept(lazy, chain -> skippedResult(newResult, status, disabled));
        module.intercept(live, chain -> null);
        module.intercept(request, chain -> {
            module.trace("WeType RFix update request blocked");
            return null;
        });
    }

    private static Object skippedResult(Constructor<?> ctor, Field status, Object disabled)
            throws ReflectiveOperationException {
        Object result = ctor.newInstance();
        status.set(result, disabled);
        return result;
    }
}
