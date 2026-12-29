package si.envirowatchsi.pora;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.HttpUrl;

/** Foreground simulation of measurements sent through the existing mobile API. */
public final class SimulationActivity extends Activity {
    private static final String[] TOPICS = {
            "weather/clouds", "weather/temperature", "weather/humidity"
    };
    private static final String DEBUG_ENDPOINT = "http://127.0.0.1:3000/api/mobile/measurements";
    private static final int DECIMAL_INPUT = InputType.TYPE_CLASS_NUMBER
            | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Spinner type;
    private EditText minimum, maximum, interval, latitude, longitude, endpoint;
    private Button sendOnce, startStop;
    private TextView status;
    private boolean running;
    private long requestGeneration;
    private Call activeCall;
    private Settings periodicSettings;

    private record Settings(String topic, double minimum, double maximum,
                            int intervalSeconds, double latitude, double longitude,
                            String endpoint) { }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            if (activeCall == null) {
                send(periodicSettings);
            } else {
                status.setText(R.string.simulation_waiting_response);
            }
            handler.postDelayed(this, TimeUnit.SECONDS.toMillis(periodicSettings.intervalSeconds()));
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(245, 249, 246));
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

        addText(content, R.string.simulation, 30);
        addText(content, R.string.simulation_description, 16);
        addText(content, R.string.simulation_type, 16);
        type = new Spinner(this);
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(this,
                R.array.simulation_types, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        type.setAdapter(adapter);
        content.addView(type);

        minimum = addInput(content, R.string.simulation_minimum, R.string.simulation_minimum_hint, DECIMAL_INPUT);
        maximum = addInput(content, R.string.simulation_maximum, R.string.simulation_maximum_hint, DECIMAL_INPUT);
        interval = addInput(content, R.string.simulation_interval, R.string.simulation_interval_hint,
                InputType.TYPE_CLASS_NUMBER);
        addText(content, R.string.simulation_location_description, 16);
        latitude = addInput(content, R.string.simulation_latitude, R.string.simulation_latitude_hint, DECIMAL_INPUT);
        longitude = addInput(content, R.string.simulation_longitude, R.string.simulation_longitude_hint, DECIMAL_INPUT);
        endpoint = addInput(content, R.string.simulation_endpoint, R.string.simulation_endpoint_hint,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);

        minimum.setText(value(state, "minimum", "20"));
        maximum.setText(value(state, "maximum", "80"));
        interval.setText(value(state, "interval", "30"));
        latitude.setText(value(state, "latitude", ""));
        longitude.setText(value(state, "longitude", ""));
        endpoint.setText(value(state, "endpoint", isDebugBuild() ? DEBUG_ENDPOINT : ""));
        if (state != null) type.setSelection(state.getInt("type", 0));

        sendOnce = addButton(content, R.string.simulation_send_once);
        sendOnce.setOnClickListener(view -> {
            Settings settings = readSettings();
            if (settings != null) send(settings);
        });
        startStop = addButton(content, R.string.simulation_start);
        startStop.setOnClickListener(view -> {
            if (running) {
                stopSimulation(true);
            } else {
                Settings settings = readSettings();
                if (settings == null) return;
                periodicSettings = settings;
                running = true;
                updateControls();
                handler.post(tick);
            }
        });
        status = addText(content, R.string.simulation_ready, 16);
        Button back = addButton(content, R.string.back_home);
        back.setOnClickListener(view -> finish());
        setContentView(scroll);
        updateControls();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("type", type.getSelectedItemPosition());
        state.putString("minimum", minimum.getText().toString());
        state.putString("maximum", maximum.getText().toString());
        state.putString("interval", interval.getText().toString());
        state.putString("latitude", latitude.getText().toString());
        state.putString("longitude", longitude.getText().toString());
        state.putString("endpoint", endpoint.getText().toString());
    }

    @Override protected void onPause() {
        if (running || activeCall != null) stopSimulation(true);
        super.onPause();
    }

    private Settings readSettings() {
        Double low = readNumber(minimum);
        Double high = readNumber(maximum);
        Double lat = readNumber(latitude);
        Double lon = readNumber(longitude);
        if (low == null || high == null || lat == null || lon == null) return null;

        int selectedType = type.getSelectedItemPosition();
        if (low > high || low < -1000 || high > 1000
                || (selectedType != 1 && (low < 0 || high > 100))) {
            maximum.setError(getString(R.string.simulation_range_error));
            return null;
        }
        if (Math.abs(lat) > 90) {
            latitude.setError(getString(R.string.simulation_latitude_error));
            return null;
        }
        if (Math.abs(lon) > 180) {
            longitude.setError(getString(R.string.simulation_longitude_error));
            return null;
        }

        int seconds;
        try {
            seconds = Integer.parseInt(interval.getText().toString().trim());
            if (seconds < 1 || seconds > 86400) throw new NumberFormatException();
        } catch (NumberFormatException error) {
            interval.setError(getString(R.string.simulation_interval_error));
            return null;
        }

        HttpUrl url;
        try {
            url = HttpUrl.get(endpoint.getText().toString().trim());
            if (!isDebugBuild() && !url.isHttps()) throw new IllegalArgumentException();
        } catch (IllegalArgumentException error) {
            endpoint.setError(getString(R.string.simulation_endpoint_error));
            return null;
        }
        return new Settings(TOPICS[selectedType], low, high, seconds, lat, lon, url.toString());
    }

    private Double readNumber(EditText field) {
        try {
            double value = Double.parseDouble(field.getText().toString().trim().replace(',', '.'));
            if (!Double.isFinite(value)) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException error) {
            field.setError(getString(R.string.simulation_number_error));
            return null;
        }
    }

    private void send(Settings settings) {
        double value = settings.minimum() == settings.maximum() ? settings.minimum()
                : ThreadLocalRandom.current().nextDouble(settings.minimum(), settings.maximum());
        value = Math.round(value * 100.0) / 100.0;
        double sentValue = value;
        long generation = ++requestGeneration;
        status.setText(R.string.upload_sending);
        MeasurementUploadClient client = new MeasurementUploadClient(settings.endpoint());
        var capture = new MeasurementUploadClient.Capture(settings.topic(), Instant.now(),
                settings.latitude(), settings.longitude());
        activeCall = client.uploadSimulation(capture, value, result -> runOnUiThread(() -> {
            if (generation != requestGeneration || isFinishing() || isDestroyed()) return;
            activeCall = null;
            if (result.successful()) {
                status.setText(getString(R.string.simulation_sent_value, sentValue));
            } else if (result.error() != null) {
                status.setText(R.string.upload_network_error);
            } else {
                status.setText(getString(R.string.upload_http_error, result.statusCode()));
            }
            updateControls();
        }));
        updateControls();
    }

    private void stopSimulation(boolean showStatus) {
        running = false;
        handler.removeCallbacks(tick);
        requestGeneration++;
        if (activeCall != null) {
            activeCall.cancel();
            activeCall = null;
        }
        if (showStatus) status.setText(R.string.simulation_stopped);
        updateControls();
    }

    private void updateControls() {
        boolean canEdit = !running;
        type.setEnabled(canEdit);
        for (EditText field : new EditText[]{minimum, maximum, interval, latitude, longitude, endpoint}) {
            field.setEnabled(canEdit);
        }
        sendOnce.setEnabled(canEdit && activeCall == null);
        startStop.setEnabled(running || activeCall == null);
        startStop.setText(running ? R.string.simulation_stop : R.string.simulation_start);
    }

    private EditText addInput(LinearLayout content, int label, int hint, int inputType) {
        addText(content, label, 16);
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setInputType(inputType);
        field.setSingleLine(true);
        content.addView(field);
        return field;
    }

    private TextView addText(LinearLayout content, int label, int size) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextColor(Color.rgb(25, 50, 42));
        view.setTextSize(size);
        view.setPadding(0, dp(8), 0, dp(4));
        content.addView(view);
        return view;
    }

    private Button addButton(LinearLayout content, int label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        content.addView(button);
        return button;
    }

    private String value(Bundle state, String key, String fallback) {
        return state == null ? fallback : state.getString(key, fallback);
    }

    private boolean isDebugBuild() {
        return (getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
