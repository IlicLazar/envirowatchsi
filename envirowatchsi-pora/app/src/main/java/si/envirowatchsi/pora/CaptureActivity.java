package si.envirowatchsi.pora;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.TimeUnit;
import java.io.File;
import java.time.Instant;
import java.util.Locale;

/** Foreground capture of sky photographs with location and UTC time. */
public final class CaptureActivity extends Activity implements SkyCamera.Listener, LocationListener {
    private static final int PERMISSIONS = 1;
    private static final long MAX_LOCATION_AGE = TimeUnit.MINUTES.toMillis(2);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SkyCamera camera;
    private SkyAnalysisClient analysis;
    private LocationManager locations;
    private Location location;
    private TextView status;
    private EditText interval;
    private Button once, periodic, permission;
    private boolean cameraReady, running, resumed, requestedPermissions;
    private int intervalSeconds;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running || !resumed) return;
            takePhoto();
            handler.postDelayed(this, TimeUnit.SECONDS.toMillis(intervalSeconds));
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        analysis = new SkyAnalysisClient(getString(R.string.sky_analysis_url));
        locations = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        requestedPermissions = state != null && state.getBoolean("requestedPermissions");
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(245, 249, 246));
        root.setPadding(dp(16), dp(24), dp(16), dp(16));
        TextView title = new TextView(this);
        title.setText(R.string.sky_capture_title);
        title.setTextSize(24);
        root.addView(title);
        TextureView preview = new TextureView(this);
        root.addView(preview, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        camera = new SkyCamera(this, preview, this);
        status = new TextView(this);
        root.addView(status);
        permission = button(R.string.capture_allow);
        permission.setOnClickListener(view -> requestCapturePermissions());
        root.addView(permission);
        TextView label = new TextView(this);
        label.setText(R.string.capture_interval);
        root.addView(label);
        interval = new EditText(this);
        interval.setInputType(InputType.TYPE_CLASS_NUMBER);
        interval.setSingleLine(true);
        interval.setText(getPreferences(MODE_PRIVATE).getString("cameraInterval", "30"));
        root.addView(interval);
        once = button(R.string.capture_once);
        once.setOnClickListener(view -> takePhoto());
        root.addView(once);
        periodic = button(R.string.capture_start);
        periodic.setOnClickListener(view -> togglePeriodic());
        root.addView(periodic);
        setContentView(root);
        updateControls();
    }

    private Button button(int label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        return button;
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (hasPermissions()) startSensors();
        else {
            status.setText(R.string.capture_permissions);
            updateControls();
            if (!requestedPermissions) requestCapturePermissions();
        }
    }

    @Override protected void onPause() {
        resumed = false;
        stopPeriodic();
        camera.stop();
        try {
            locations.removeUpdates(this);
        } catch (SecurityException ignored) {
            // Permission may not have been granted yet.
        }
        location = null;
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("requestedPermissions", requestedPermissions);
        super.onSaveInstanceState(state);
    }

    private boolean hasPermissions() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                && (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED);
    }

    private void requestCapturePermissions() {
        requestedPermissions = true;
        requestPermissions(new String[]{Manifest.permission.CAMERA, Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION}, PERMISSIONS);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != PERMISSIONS) return;
        if (hasPermissions() && resumed) startSensors();
        else if (!hasPermissions()) { status.setText(R.string.capture_permissions); updateControls(); }
    }

    @SuppressLint("MissingPermission")
    private void startSensors() {
        if (!resumed || !hasPermissions()) return;
        status.setText(R.string.capture_camera_wait);
        camera.start();
        for (String provider : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER}) {
            try {
                if (!locations.isProviderEnabled(provider)) continue;
                Location last = locations.getLastKnownLocation(provider);
                if (last != null) onLocationChanged(last);
                locations.requestLocationUpdates(provider, 1000, 0, this);
            } catch (SecurityException | IllegalArgumentException ignored) {
                // Approximate permission or a missing provider may exclude this source.
            }
        }
        updateControls();
    }

    @Override public void onLocationChanged(Location fix) {
        boolean wasFresh = freshLocation();
        if (location == null || fix.getElapsedRealtimeNanos() > location.getElapsedRealtimeNanos()) {
            location = new Location(fix);
        }
        if (!wasFresh && cameraReady && freshLocation() && !running) status.setText(R.string.capture_ready);
        updateControls();
    }

    @SuppressWarnings("deprecation")
    @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
    @Override public void onProviderEnabled(String provider) { if (resumed) startSensors(); }
    @Override public void onProviderDisabled(String provider) { updateControls(); }

    private boolean freshLocation() {
        return location != null && SystemClock.elapsedRealtime() - TimeUnit.NANOSECONDS.toMillis(
                location.getElapsedRealtimeNanos()) <= MAX_LOCATION_AGE;
    }

    private void updateControls() {
        if (status == null) return;
        boolean allowed = hasPermissions();
        boolean ready = allowed && cameraReady && freshLocation();
        permission.setVisibility(allowed ? View.GONE : View.VISIBLE);
        once.setEnabled(ready && !running);
        periodic.setEnabled(running || ready);
        interval.setEnabled(!running);
        periodic.setText(running ? R.string.capture_stop : R.string.capture_start);
        if (allowed && cameraReady && !freshLocation()) status.setText(R.string.capture_location_wait);
    }

    private boolean takePhoto() {
        if (!cameraReady || !freshLocation()) {
            status.setText(R.string.capture_location_wait);
            updateControls();
            return false;
        }
        if (!camera.capture(new Location(location))) {
            status.setText(R.string.capture_error);
            return false;
        }
        return true;
    }

    private void togglePeriodic() {
        if (running) { stopPeriodic(); return; }
        try {
            intervalSeconds = Integer.parseInt(interval.getText().toString().trim());
            if (intervalSeconds < 1 || intervalSeconds > 86400) throw new NumberFormatException();
        } catch (NumberFormatException exception) {
            interval.setError(getString(R.string.capture_interval_error));
            return;
        }
        getPreferences(MODE_PRIVATE).edit().putString("cameraInterval", Integer.toString(intervalSeconds)).apply();
        running = true;
        status.setText(R.string.capture_periodic);
        updateControls();
        handler.post(tick);
    }

    private void stopPeriodic() {
        handler.removeCallbacks(tick);
        if (running) status.setText(R.string.capture_stopped);
        running = false;
        updateControls();
    }

    @Override public void onCameraReady(boolean ready) {
        cameraReady = ready;
        if (ready) status.setText(freshLocation() ? R.string.capture_ready : R.string.capture_location_wait);
        updateControls();
    }

    @Override public void onCaptureSaved(File photo, Instant timestamp, double latitude, double longitude) {
        if (resumed) status.setText("Posnetek shranjen. Pošiljanje v analizo …");
        analysis.analyze(photo, timestamp, latitude, longitude, new SkyAnalysisClient.Listener() {
            @Override public void onResult(double percentage, String cloudClass) {
                handler.post(() -> {
                    if (resumed) status.setText(String.format(Locale.getDefault(),
                            "Analiza uspešna: %.1f %% oblakov (%s).", percentage, cloudClass));
                });
            }

            @Override public void onError(String message) {
                handler.post(() -> {
                    if (resumed) status.setText("Posnetek je lokalno shranjen. " + message);
                });
            }
        });
    }

    @Override public void onCameraError() {
        if (resumed) status.setText(R.string.capture_error);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
}
