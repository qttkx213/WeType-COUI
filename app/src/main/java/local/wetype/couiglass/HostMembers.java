package local.wetype.couiglass;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

final class HostMembers {
    private static final String HOST = "com.tencent.wetype.plugin.hld.";

    static Method bySignature(Class<?> owner, Class<?> returns, Class<?>... params)
            throws NoSuchMethodException {
        Method match = null;
        for (Method candidate : owner.getDeclaredMethods()) {
            if (candidate.getReturnType() != returns || !Arrays.equals(candidate.getParameterTypes(), params)
                    || Modifier.isStatic(candidate.getModifiers()) || candidate.isBridge()) continue;
            if (match != null) throw new NoSuchMethodException("Ambiguous method in " + owner.getName());
            match = candidate;
        }
        if (match == null) throw new NoSuchMethodException("No matching method in " + owner.getName());
        match.setAccessible(true);
        return match;
    }

    static Method keyLookup(Class<?> keyboard) throws ReflectiveOperationException {
        Method selected = keyboard.getMethod("getActionButton");
        return bySignature(selected.getDeclaringClass(), selected.getReturnType(), String.class, boolean.class);
    }

    static Method t9Geometry(Class<?> keyboard, Method lookup) throws ReflectiveOperationException {
        return DrawHooks.method(keyboard, keyAlias(lookup, "getIsT9", "Y1", "W1"), boolean.class);
    }

    // These obfuscated methods have multiple same-signature peers. Only use aliases from the verified key API shape.
    static String keyAlias(Method lookup, String unobfuscated, String legacy, String newer) {
        return switch (lookup.getName()) {
            case "w1" -> legacy;
            case "u1" -> newer;
            default -> unobfuscated;
        };
    }

    static Method dimensionScale(ClassLoader loader) throws ReflectiveOperationException {
        for (String name : new String[]{"q1", "p1"}) {
            try {
                Class<?> type = Class.forName(HOST + "utils." + name, false, loader);
                Method scale = DrawHooks.method(type, "m0", int.class, int.class);
                if (Modifier.isStatic(scale.getModifiers())) return scale;
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {}
        }
        throw new NoSuchMethodException("WeType keyboard dimension scale");
    }

    static Class<?> settings(ClassLoader loader) throws ReflectiveOperationException {
        for (String name : new String[]{"WxImeSettingUtil", "i1", "h1"}) {
            try {
                Class<?> type = Class.forName(HOST + "utils." + name, false, loader);
                var instance = type.getField("a");
                if (Modifier.isStatic(instance.getModifiers()) && instance.getType() == type) return type;
            } catch (ClassNotFoundException | NoSuchFieldException ignored) {
                // A class taking an old name must not be mistaken for the settings singleton.
            }
        }
        throw new ClassNotFoundException("WeType settings singleton");
    }
}
