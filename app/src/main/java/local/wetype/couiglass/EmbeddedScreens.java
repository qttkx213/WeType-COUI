package local.wetype.couiglass;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

/** The local test wrapper declares these activities, while their classes and resources
 * belong to the bundled module. Only resolve our explicit, private components here. */
final class EmbeddedScreens {
    private static final String SETTINGS =
            "com.tencent.wetype.plugin.hld.reactnative.activity.ImeMainSettingActivity";

    static void install(WeTypeModule module) throws ReflectiveOperationException {
        SettingsScreen.embeddedPath = module.getModuleApplicationInfo().sourceDir;
        var create = Instrumentation.class.getMethod("newActivity", ClassLoader.class, String.class, Intent.class);
        module.intercept(create, chain -> {
            String name = (String) chain.getArg(1);
            if (ModuleSettings.class.getName().equals(name)) return new ModuleSettings();
            if (AppearanceActivity.class.getName().equals(name)) return new AppearanceActivity();
            if (DynamicColorActivity.class.getName().equals(name)) return new DynamicColorActivity();
            return chain.proceed();
        });
        // The settings Activity can be loaded by a different class loader after a host
        // update. Observe the actual instance resumed by Android, without loading it early.
        module.intercept(Instrumentation.class.getMethod("callActivityOnResume", Activity.class), chain -> {
            Object result = chain.proceed();
            Activity activity = (Activity) chain.getArg(0);
            if (SETTINGS.equals(activity.getClass().getName())) {
                activity.getWindow().getDecorView().post(() -> attach(module, activity, 0));
            }
            return result;
        });
        module.trace("Embedded settings ready");
    }

    private static void attach(WeTypeModule module, Activity activity, int attempt) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        try {
            if (EmbeddedTile.attach(activity, () -> open(activity))) {
                module.trace("Embedded settings tile attached");
            } else if (attempt < 4) {
                // Cold starts may create the React root after the first resumed frame.
                activity.getWindow().getDecorView().postDelayed(() -> attach(module, activity, attempt + 1),
                        64L << attempt);
            } else {
                module.trace("Embedded settings root unavailable");
            }
        } catch (RuntimeException | LinkageError error) {
            module.warn("Embedded settings tile unavailable", error);
        }
    }

    private static void open(Activity activity) {
        try {
            activity.startActivity(new Intent(activity, ModuleSettings.class));
        } catch (RuntimeException e) {
            Log.w("WeTypeCOUI", "Cannot open embedded settings", e);
            Toast.makeText(activity, "无法打开微键设置", Toast.LENGTH_SHORT).show();
        }
    }
}
