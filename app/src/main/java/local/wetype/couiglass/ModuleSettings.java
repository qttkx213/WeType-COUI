package local.wetype.couiglass;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public final class ModuleSettings extends Activity {
    private static final Framework FRAMEWORK = new Framework();
    private Switch block;
    private TextView status;
    private SharedPreferences prefs;
    private boolean saved;
    private boolean updating;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int inset = Math.round(24 * getResources().getDisplayMetrics().density);
        content.setPadding(inset, inset, inset, inset);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        scroll.addView(content, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        block = new Switch(this);
        block.setText(R.string.hot_update_switch);
        block.setTextSize(18);
        block.setMinHeight(inset * 2);
        block.setEnabled(false);
        block.setChecked(HotUpdateBlocker.DEFAULT_ENABLED);
        block.setOnCheckedChangeListener((view, value) -> save(value));
        content.addView(block, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView summary = new TextView(this);
        summary.setText(R.string.hot_update_summary);
        summary.setTextSize(16);
        summary.setPadding(0, inset / 2, 0, inset);
        content.addView(summary);
        status = new TextView(this);
        status.setTextSize(14);
        status.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        content.addView(status);
        setContentView(scroll);
        WindowInsetsController controller = getWindow().getInsetsController();
        if (controller != null) {
            boolean light = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    != Configuration.UI_MODE_NIGHT_YES;
            int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(light ? flags : 0, flags);
        }
    }

    @Override protected void onStart() {
        super.onStart();
        FRAMEWORK.attach(this);
    }

    @Override protected void onStop() {
        FRAMEWORK.detach(this);
        super.onStop();
    }

    private void connect(XposedService service) {
        prefs = null;
        saved = HotUpdateBlocker.DEFAULT_ENABLED;
        try {
            if (service != null && (service.getFrameworkProperties() & XposedService.PROP_CAP_REMOTE) != 0) {
                var remote = service.getRemotePreferences(HotUpdateBlocker.GROUP);
                saved = remote.getBoolean(HotUpdateBlocker.KEY, HotUpdateBlocker.DEFAULT_ENABLED);
                prefs = remote;
            }
        } catch (RuntimeException ignored) {
            // Keep the switch disabled when the framework cannot provide its own settings store.
        }
        setChecked(saved);
        block.setEnabled(prefs != null);
        status.setText(prefs == null ? R.string.hot_update_need_framework : R.string.hot_update_restart);
    }

    private void setChecked(boolean checked) {
        updating = true;
        block.setChecked(checked);
        updating = false;
    }

    private void save(boolean value) {
        if (updating || prefs == null || value == saved) return;
        try {
            if (prefs.edit().putBoolean(HotUpdateBlocker.KEY, value).commit()) {
                saved = value;
                Toast.makeText(this, R.string.hot_update_restart, Toast.LENGTH_LONG).show();
                return;
            }
        } catch (RuntimeException ignored) {
            // Don't display a change that could not reach LSPosed.
        }
        setChecked(saved);
        Toast.makeText(this, R.string.hot_update_save_failed, Toast.LENGTH_SHORT).show();
    }

    private static final class Framework implements XposedServiceHelper.OnServiceListener {
        private final Handler main = new Handler(Looper.getMainLooper());
        private ModuleSettings screen;
        private XposedService service;
        private boolean registered;

        void attach(ModuleSettings screen) {
            this.screen = screen;
            if (!registered) {
                registered = true;
                XposedServiceHelper.registerListener(this);
            }
            screen.connect(service);
        }

        void detach(ModuleSettings screen) { if (this.screen == screen) this.screen = null; }

        @Override public void onServiceBind(XposedService next) {
            main.post(() -> {
                service = next;
                if (screen != null) screen.connect(next);
            });
        }

        @Override public void onServiceDied(XposedService dead) {
            main.post(() -> {
                if (service != dead) return;
                service = null;
                if (screen != null) screen.connect(null);
            });
        }
    }
}
