package si.envirowatchsi.pora;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.time.Instant;

public final class MainActivity extends Activity {
    private static final String STATE_SCREEN = "screen";
    private static final int BACKGROUND = Color.rgb(245, 249, 246);
    private static final int INK = Color.rgb(25, 50, 42);
    private static final int GREEN = Color.rgb(28, 93, 73);
    private Screen screen = Screen.HOME;
    private OnBackInvokedCallback backCallback;

    private enum Screen {
        HOME(R.string.app_name, R.string.home_description),
        CAPTURE(R.string.capture, R.string.capture_pending),
        SIMULATION(R.string.simulation, R.string.simulation_pending),
        EVENT(R.string.event, R.string.event_pending);

        final int title;
        final int description;

        Screen(int title, int description) {
            this.title = title;
            this.description = description;
        }
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            screen = Screen.valueOf(state.getString(STATE_SCREEN, Screen.HOME.name()));
        }
        show(screen);
    }

    // Android 13 and later dispatch back through updateBackCallback().
    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (Build.VERSION.SDK_INT >= 33 || screen == Screen.HOME) {
            super.onBackPressed();
        } else {
            show(Screen.HOME);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putString(STATE_SCREEN, screen.name());
        super.onSaveInstanceState(state);
    }

    private void show(Screen destination) {
        screen = destination;
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BACKGROUND);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                content.setPadding(dp(24) + bars.left, dp(32) + bars.top,
                        dp(24) + bars.right, dp(24) + bars.bottom);
            } else {
                content.setPadding(dp(24), dp(32), dp(24), dp(24));
            }
            return insets;
        });
        scroll.addView(content);

        content.addView(text(destination.title, 30));
        TextView description = text(destination.description, 16);
        description.setPadding(0, dp(8), 0, dp(24));
        content.addView(description);

        if (destination == Screen.HOME) {
            addButton(content, R.string.capture, Screen.CAPTURE);
            addButton(content, R.string.simulation, Screen.SIMULATION);
            addButton(content, R.string.event, Screen.EVENT);
        } else if (destination != Screen.CAPTURE) {
            addButton(content, R.string.back_home, Screen.HOME);
        }
        if (destination == Screen.SIMULATION
                && (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            addUploadCheck(content);
        }
        setContentView(scroll);
        updateBackCallback();
    }

    private void updateBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return;
        OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
        if (screen == Screen.HOME && backCallback != null) {
            dispatcher.unregisterOnBackInvokedCallback(backCallback);
            backCallback = null;
        } else if (screen != Screen.HOME && backCallback == null) {
            backCallback = () -> show(Screen.HOME);
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
    }

    private void addUploadCheck(LinearLayout content) {
        Button send = new Button(this);
        send.setText(R.string.send_test_measurement);
        send.setAllCaps(false);
        TextView status = text(R.string.upload_waiting, 16);
        content.addView(send);
        content.addView(status);

        MeasurementUploadClient client = new MeasurementUploadClient(
                "http://127.0.0.1:3000/api/mobile/measurements");
        send.setOnClickListener(view -> {
            send.setEnabled(false);
            status.setText(R.string.upload_sending);
            var capture = new MeasurementUploadClient.Capture(
                    "weather/clouds", Instant.now(), 46.55, 15.64);
            client.uploadSimulation(capture, 40, result -> runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !status.isAttachedToWindow()) return;
                send.setEnabled(true);
                if (result.successful()) {
                    status.setText(R.string.upload_success);
                } else if (result.error() != null) {
                    status.setText(R.string.upload_network_error);
                } else {
                    status.setText(getString(R.string.upload_http_error, result.statusCode()));
                }
            }));
        });
    }

    private TextView text(int label, int size) {
        TextView text = new TextView(this);
        text.setText(label);
        text.setTextColor(INK);
        text.setTextSize(size);
        return text;
    }

    private void addButton(LinearLayout content, int label, Screen destination) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(ColorStateList.valueOf(GREEN));
        button.setMinHeight(dp(52));
        button.setOnClickListener(view -> {
            if (destination == Screen.CAPTURE) {
                startActivity(new Intent(this, CaptureActivity.class));
            } else {
                show(destination);
            }
        });

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        content.addView(button, params);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
