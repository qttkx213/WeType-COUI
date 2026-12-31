package local.wetype.couiglass;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;

import io.github.libxposed.api.XposedModule;

public final class WeTypeModule extends XposedModule {
    private static final String TAG = "WeTypeCOUI";
    private static final String PACKAGE = "com.tencent.wetype";
    private static final String IME_PROCESS = PACKAGE + ":hld";
    private static final String HOST = PACKAGE + ".plugin.hld.";
    private static final String SERVICE = HOST + "WxHldService";
    private String processName;
    private boolean entryInstalled;
    private boolean hostHooksInstalled;
    private Class<?> keyView;
    private Method darkSkin;
    private KeyboardTheme theme;
    private InputMethodService service;
    private KeyboardStyle style;
    private boolean overlayEditorBackdrop;
    private volatile int letterCase;
    private boolean blockAtStartup;
    private volatile BoardAppearance appearance = BoardAppearance.DEFAULT;
    private android.os.Handler refreshHandler;
    // RemotePreferences holds listeners weakly. Keep this one for the IME process lifetime.
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener = (prefs, key) -> {
        if (key != null && !KeyboardSettings.LETTER_CASE.equals(key) && !key.startsWith(BoardAppearance.PREFIX)) return;
        if (!refreshHandler.hasMessages(0)) refreshHandler.sendEmptyMessage(0);
    };

    // Scope the command to the live keyboard service, not the main WeType process. Only the
    // module signing identity may send it. An APK update can detach the old preferences listener.
    private final BroadcastReceiver keyboardControl = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (BuildConfig.EMBEDDED && KeyboardSettings.APPEARANCE.equals(intent.getAction())) {
                // The full snapshot includes removals (e.g. restoring a single key).
                Bundle values = intent.getExtras();
                var overrides = new HashMap<String, Object>();
                if (values != null) {
                    for (String name : values.keySet()) {
                        if (!name.startsWith(BoardAppearance.PREFIX)) continue;
                        Object value = values.get(name);
                        if (value instanceof String || value instanceof Integer) overrides.put(name, value);
                    }
                }
                letterCase = intent.getIntExtra(KeyboardSettings.LETTER_CASE, KeyboardSettings.FOLLOW_SHIFT);
                appearance = BoardAppearance.read(overrides);
                refreshAppearance();
                return;
            }
            if (style == null || service == null) return;
            int pid = android.os.Process.myPid();
            if (KeyboardSettings.STATUS.equals(intent.getAction()) && isOrderedBroadcast()) {
                setResultCode(pid);
                setResultData(BuildConfig.VERSION_NAME);
                getResultExtras(true).putBoolean(HotUpdateBlocker.KEY, blockAtStartup);
                if (intent.getBooleanExtra(ToolbarLayout.EXTRA, false)) {
                    int[] actions = style.toolbarSnapshot();
                    if (actions != null) getResultExtras(true).putIntArray(ToolbarLayout.EXTRA, actions);
                }
            } else if (KeyboardSettings.RESTART.equals(intent.getAction()) && intent.getIntExtra("pid", -1) == pid) {
                trace("Restart requested by module settings");
                android.os.Process.killProcess(pid);
            }
        }
    };

    private void readAppearance(SharedPreferences prefs) {
        try {
            letterCase = prefs.getInt(KeyboardSettings.LETTER_CASE, KeyboardSettings.FOLLOW_SHIFT);
            appearance = BoardAppearance.read(prefs.getAll());
        } catch (RuntimeException error) {
            warn("Unable to refresh keyboard appearance", error);
        }
    }

    int letterCase() { return letterCase; }
    BoardAppearance appearance() { return appearance; }
    private void refreshAppearance() {
        if (theme != null) theme.update(this, appearance.getTheme());
        if (style != null) style.appearanceChanged();
    }
    private static volatile boolean editorContentKept;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.getProcessName();
        if (IME_PROCESS.equals(processName)) trace("Module loaded in the WeType IME process");
    }

    @Override public void onPackageLoaded(PackageLoadedParam param) {
        if (isIme(param)) installEntry();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        if (isIme(param)) installEntry();
        String process = currentProcess();
        if (param.isFirstPackage() && PACKAGE.equals(param.getPackageName()) && process != null
                && (process.equals(PACKAGE) || process.startsWith(PACKAGE + ":"))) {
            if (BuildConfig.EMBEDDED && PACKAGE.equals(process)) {
                installFeature("Embedded settings", () -> EmbeddedScreens.install(this));
            }
            installFeature("WeType RFix filter", () -> {
                blockAtStartup = blocksHotUpdates();
                if (blockAtStartup) {
                    // This runs before Application.attach(), where WeType can already load a patch.
                    HotUpdateBlocker.install(this, param.getClassLoader());
                }
            });
        }
    }

    private boolean blocksHotUpdates() {
        try {
            if ((getFrameworkProperties() & PROP_CAP_REMOTE) != 0) {
                return getRemotePreferences(HotUpdateBlocker.GROUP)
                        .getBoolean(HotUpdateBlocker.KEY, HotUpdateBlocker.DEFAULT_ENABLED);
            }
        } catch (RuntimeException failure) {
            trace("WeType RFix preference unavailable: " + failure.getClass().getSimpleName());
        }
        return HotUpdateBlocker.DEFAULT_ENABLED;
    }

    private String currentProcess() { return processName != null ? processName : Application.getProcessName(); }

    private boolean isIme(PackageLoadedParam param) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && PACKAGE.equals(param.getPackageName()) && IME_PROCESS.equals(currentProcess());
    }

    private synchronized void installEntry() {
        if (entryInstalled) return;
        try {
            Class<InputMethodService> ime = InputMethodService.class;
            Method create = ime.getMethod("onCreate");
            Method setInput = ime.getMethod("setInputView", View.class);
            Method startInput = ime.getMethod("onStartInput", EditorInfo.class, boolean.class);
            Method shown = ime.getMethod("onWindowShown");
            Method hidden = ime.getMethod("onWindowHidden");
            Method config = ime.getMethod("onConfigurationChanged", Configuration.class);
            Method destroy = ime.getMethod("onDestroy");
            intercept(create, chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof InputMethodService instance) prepare(instance);
                return result;
            });
            intercept(setInput, chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof InputMethodService instance) {
                    prepare(instance);
                    if (owns(chain) && chain.getArg(0) instanceof View input) style.bind(input);
                }
                return result;
            });
            intercept(startInput, chain -> {
                Object result = chain.proceed();
                if (owns(chain)) {
                    updateEditorBackdrop((EditorInfo) chain.getArg(0));
                    style.refresh();
                }
                return result;
            });
            intercept(shown, chain -> {
                Object result = chain.proceed();
                if (chain.getThisObject() instanceof InputMethodService instance) {
                    prepare(instance);
                    if (owns(chain)) {
                        View input = currentInputView(instance);
                        if (input != null) style.bind(input);
                        style.show();
                    }
                }
                return result;
            });
            intercept(hidden, chain -> {
                if (owns(chain)) {
                    style.hide();
                    editorContentKept = false;
                }
                return chain.proceed();
            });
            intercept(config, chain -> {
                Object result = chain.proceed();
                if (owns(chain)) style.refresh();
                return result;
            });
            intercept(destroy, chain -> {
                if (owns(chain)) {
                    style.unbind();
                    style = null;
                    service = null;
                    overlayEditorBackdrop = false;
                    editorContentKept = false;
                }
                return chain.proceed();
            });
            entryInstalled = true;
            trace("WeType IME lifecycle hooks installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            warn("WeType input service is unavailable", failure);
        }
    }

    private void prepare(InputMethodService ime) {
        if (service == ime || !SERVICE.equals(ime.getClass().getName())) return;
        try {
            if (!hostHooksInstalled) installHostHooks(ime);
            if (style != null) style.unbind();
            style = new KeyboardStyle(this, ime, keyView, darkSkin);
            service = ime;
        } catch (RuntimeException | LinkageError failure) {
            warn("Keyboard material setup failed", failure);
        }
    }

    private void installHostHooks(InputMethodService ime) {
        hostHooksInstalled = true;
        ClassLoader loader = ime.getClass().getClassLoader();
        installFeature("Keyboard status", () -> {
            IntentFilter filter = new IntentFilter(KeyboardSettings.STATUS);
            filter.addAction(KeyboardSettings.RESTART);
            Context app = ime.getApplicationContext();
            if (BuildConfig.EMBEDDED) {
                filter.addAction(KeyboardSettings.APPEARANCE);
                androidx.core.content.ContextCompat.registerReceiver(app, keyboardControl, filter,
                        androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            } else if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(keyboardControl, filter, KeyboardSettings.CONTROL, null, Context.RECEIVER_EXPORTED);
            } else {
                app.registerReceiver(keyboardControl, filter, KeyboardSettings.CONTROL, null);
            }
        });
        installFeature("Keyboard preferences", () -> {
            if ((getFrameworkProperties() & PROP_CAP_REMOTE) == 0) return;
            SharedPreferences prefs = getRemotePreferences(HotUpdateBlocker.GROUP);
            // Keep the Xposed-only module out of R8's shared Compose startup Runnables.
            refreshHandler = new android.os.Handler(ime.getMainLooper()) {
                @Override public void handleMessage(android.os.Message message) {
                    readAppearance(prefs);
                    refreshAppearance();
                }
            };
            prefs.registerOnSharedPreferenceChangeListener(settingsListener);
            readAppearance(prefs);
        });
        installFeature("Host resource names", () -> {
            int recognized = HostResources.install(loader, ime.getResources());
            long version = ime.getPackageManager().getPackageInfo(PACKAGE, 0).getLongVersionCode();
            trace("WeType " + version + ", API=" + getApiVersion() + "; resolved resources=" + recognized);
        });
        Class<?> candidateKeyView = optionalClass(HOST + "view.v", loader);
        if (candidateKeyView != null && View.class.isAssignableFrom(candidateKeyView)) keyView = candidateKeyView;
        Class<?> skinManager = optionalClass(HOST + "skin.e", loader);
        if (skinManager != null) {
            installFeature("Host skin mode", () -> {
                Method read = DrawHooks.method(skinManager, "l", boolean.class);
                if (Modifier.isStatic(read.getModifiers())) darkSkin = read;
                theme = new KeyboardTheme(this, skinManager);
                theme.update(this, appearance.getTheme());
            });
        }
        // Every feature validates its own bridge. A moved Canvas method must not disable the window or View hooks.
        installFeature("View button effects", new ViewHooks(this)::install);
        installFeature("Live floating keyboard", () -> FloatingKeyboard.install(this, loader));
        installFeature("Toolbar key appearance", () -> ToolbarAppearance.install(this, loader));
        installFeature("Panel key appearance", () -> PanelKeys.install(this, loader));
        installFeature("Self-drawn keys", () -> new DrawHooks(this, loader).install());
        installFeature("Candidate highlight", () -> DrawHooks.installCandidateHighlight(this, loader));
        installFeature("Candidate appearance", () -> CandidateAppearance.install(this, loader));
        installFeature("Clipboard swipe actions", () -> ClipboardRows.install(this));
        installFeature("Clipboard preview container", () -> ClipboardPreviewControls.install(loader));
        installFeature("Keyboard page transitions", () -> PageMotion.install(this, loader));
        installFeature("Toolbar pages", () -> ToolbarPager.install(this, loader));
        installFeature("Emoji and numeric controls", () -> KeyboardControls.install(this, loader));
        installFeature("Segmented tabs", () -> SegmentedTabs.install(this, loader));
        installFeature("Symbol menu", () -> SymbolMenu.install(this, loader));
        installFeature("Expanded candidate controls", () -> ExpandedCandidates.install(this, loader));
        installFeature("Expanded candidate backdrop", () -> CandidateGridBackdrop.install(this, loader));
        installFeature("Editor backdrop compatibility", () -> {
            // Apply the overlay after the navigation bar has adjusted the content inset.
            Class<?> bars = Class.forName("android.inputmethodservice.NavigationBarController");
            Method updateInsets = bars.getDeclaredMethod("updateInsets", InputMethodService.Insets.class);
            intercept(updateInsets, chain -> {
                Object result = chain.proceed();
                if (style != null && overlayEditorBackdrop) {
                    keepEditorBackdrop((InputMethodService.Insets) chain.getArg(0));
                }
                return result;
            });
        });
    }

    @FunctionalInterface
    interface Feature { void install() throws ReflectiveOperationException, PackageManager.NameNotFoundException; }

    void installFeature(String label, Feature feature) {
        try {
            feature.install();
        } catch (ReflectiveOperationException | PackageManager.NameNotFoundException | RuntimeException | LinkageError failure) {
            warn(label + " unavailable; keeping native behavior", failure);
        }
    }

    private void updateEditorBackdrop(EditorInfo editor) {
        // Notes use native IME insets for their editing toolbar and navigation buttons.
        boolean overlay = editorResizesAway(editor);
        if (editor != null && "com.itos.coui.demo".equals(editor.packageName)
                && (editor.imeOptions & EditorInfo.IME_MASK_ACTION) == EditorInfo.IME_ACTION_SEARCH) {
            try {
                String version = service.getPackageManager().getPackageInfo(editor.packageName, 0).versionName;
                overlay = version != null && switch (version) {
                    case "0.0.1-alpha16", "0.0.1-alpha17", "0.0.1-alpha18", "0.0.1-alpha20" -> true;
                    default -> false;
                };
            } catch (PackageManager.NameNotFoundException ignored) {
                // Leave layout insets alone when the installed Demo version is unknown.
            }
        }
        if (!overlay) editorContentKept = false;
        if (overlayEditorBackdrop == overlay) return;
        overlayEditorBackdrop = overlay;
        View decor = imeDecor();
        if (decor != null) decor.requestLayout();
    }

    // X search resizes its window above the keyboard (adjustResize), leaving no app content for
    // the compositor blur to sample. Keep it full-window like the COUI demo search so the keyboard
    // overlays instead of squeezing the app, and the blur samples the app rather than wallpaper/black.
    static boolean editorResizesAway(EditorInfo editor) {
        return editor != null && "com.twitter.android".equals(editor.packageName)
                && (editor.imeOptions & EditorInfo.IME_MASK_ACTION) == EditorInfo.IME_ACTION_SEARCH;
    }

    private void keepEditorBackdrop(InputMethodService.Insets insets) {
        View decor = imeDecor();
        boolean keep = style.canKeepEditorBackdrop() && service.isInputViewShown() && !service.isFullscreenMode()
                && insets.touchableInsets == InputMethodService.Insets.TOUCHABLE_INSETS_VISIBLE
                && decor != null && decor.getHeight() > insets.contentTopInsets;
        if (keep) {
            // A nonzero IME inset makes the system slide an opaque keyboard only that far.
            // With no content inset, Android uses the overlay transition with a fade and slide.
            insets.contentTopInsets = decor.getHeight();
        }
        editorContentKept = keep;
    }

    private View imeDecor() {
        Window window = service.getWindow() == null ? null : service.getWindow().getWindow();
        return window == null ? null : window.peekDecorView();
    }

    private static View currentInputView(InputMethodService ime) {
        if (ime.getWindow() == null) return null;
        Window window = ime.getWindow().getWindow();
        if (window == null) return null;
        View area = window.findViewById(android.R.id.inputArea);
        return area instanceof ViewGroup group && group.getChildCount() > 0 ? group.getChildAt(0) : null;
    }

    KeyboardStyle style() { return style; }

    static boolean editorContentKept() { return editorContentKept; }

    void intercept(Method method, Hooker callback) {
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(callback);
    }

    void trace(String message) {
        Log.i(TAG, message);
        log(Log.INFO, TAG, message);
    }

    void warn(String message, Throwable failure) {
        Log.w(TAG, message, failure);
        log(Log.WARN, TAG, message, failure);
    }

    private boolean owns(Chain chain) {
        return style != null && chain.getThisObject() == service;
    }

    private static Class<?> optionalClass(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException | LinkageError ignored) {
            return null;
        }
    }
}
