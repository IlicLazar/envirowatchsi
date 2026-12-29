package si.envirowatchsi.pora;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureFailure;
import android.hardware.camera2.CaptureRequest;
import android.location.Location;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Camera preview and JPEG capture while the capture screen is visible. */
final class SkyCamera {
    interface Listener {
        void onCameraReady(boolean ready);
        void onCaptureSaved(File photo, Instant timestamp, double latitude, double longitude);
        void onCameraError();
    }

    private record CaptureInfo(Instant timestamp, double latitude, double longitude) { }

    private static final ExecutorService FILES = Executors.newSingleThreadExecutor();
    private final Activity activity;
    private final TextureView preview;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private CameraDevice camera;
    private CameraCaptureSession session;
    private ImageReader reader;
    private Surface previewSurface;
    private CaptureInfo pending;
    private int sensorOrientation;
    private Size previewSize;
    private boolean active;
    private boolean opening;

    SkyCamera(Activity activity, TextureView preview, Listener listener) {
        this.activity = activity;
        this.preview = preview;
        this.listener = listener;
        preview.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture texture, int width, int height) {
                openIfReady();
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int width, int height) {
                configureTransform();
            }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                close();
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) { }
        });
    }

    void start() {
        active = true;
        openIfReady();
    }

    void stop() {
        active = false;
        close();
    }

    @SuppressLint("MissingPermission")
    private void openIfReady() {
        if (!active || !preview.isAvailable() || camera != null || opening
                || activity.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            CameraManager manager = (CameraManager) activity.getSystemService(Context.CAMERA_SERVICE);
            String selected = null;
            for (String id : manager.getCameraIdList()) {
                if (selected == null) selected = id;
                if (Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(
                        manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING))) {
                    selected = id;
                    break;
                }
            }
            if (selected == null) throw new IllegalStateException("No camera available");
            CameraCharacteristics characteristics = manager.getCameraCharacteristics(selected);
            var sizes = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (sizes == null) throw new IllegalStateException("No camera sizes available");
            Size[] jpegSizes = sizes.getOutputSizes(ImageFormat.JPEG);
            Size[] previewSizes = sizes.getOutputSizes(SurfaceTexture.class);
            if (jpegSizes == null || jpegSizes.length == 0 || previewSizes == null || previewSizes.length == 0)
                throw new IllegalStateException("JPEG preview unavailable");
            Size jpeg = Arrays.stream(jpegSizes)
                    .filter(s -> (long) s.getWidth() * s.getHeight() <= 1920L * 1080)
                    .max(Comparator.comparingLong(s -> (long) s.getWidth() * s.getHeight()))
                    .orElse(jpegSizes[0]);
            Size view = Arrays.stream(previewSizes)
                    .min(Comparator.comparingDouble(s -> Math.abs((double) s.getWidth() / s.getHeight()
                            - (double) jpeg.getWidth() / jpeg.getHeight()) * 10000
                            + Math.abs((long) s.getWidth() * s.getHeight() - 1280L * 720) / 1000000.0))
                    .orElse(previewSizes[0]);
            previewSize = view;
            Integer orientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensorOrientation = orientation == null ? 0 : orientation;
            SurfaceTexture texture = preview.getSurfaceTexture();
            if (texture == null) return;
            texture.setDefaultBufferSize(view.getWidth(), view.getHeight());
            previewSurface = new Surface(texture);
            reader = ImageReader.newInstance(jpeg.getWidth(), jpeg.getHeight(), ImageFormat.JPEG, 2);
            reader.setOnImageAvailableListener(this::imageAvailable, main);
            configureTransform();
            opening = true;
            manager.openCamera(selected, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice device) {
                    opening = false;
                    if (!active || reader == null || previewSurface == null) { device.close(); return; }
                    camera = device;
                    createSession(device);
                }
                @Override public void onDisconnected(CameraDevice device) { device.close(); cameraFailed(); }
                @Override public void onError(CameraDevice device, int error) { device.close(); cameraFailed(); }
            }, main);
        } catch (CameraAccessException | RuntimeException exception) {
            cameraFailed();
        }
    }

    @SuppressWarnings("deprecation")
    private void createSession(CameraDevice device) {
        try {
            device.createCaptureSession(Arrays.asList(previewSurface, reader.getSurface()),
                    new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(CameraCaptureSession configured) {
                            if (!active || camera != device) { configured.close(); return; }
                            session = configured;
                            try {
                                CaptureRequest.Builder request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                                request.addTarget(previewSurface);
                                request.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                                session.setRepeatingRequest(request.build(), null, main);
                                listener.onCameraReady(true);
                            } catch (CameraAccessException | RuntimeException exception) { cameraFailed(); }
                        }
                        @Override public void onConfigureFailed(CameraCaptureSession failed) { cameraFailed(); }
                    }, main);
        } catch (CameraAccessException | RuntimeException exception) { cameraFailed(); }
    }

    boolean capture(Location location) {
        if (camera == null || session == null || reader == null || pending != null) return false;
        pending = new CaptureInfo(Instant.now(), location.getLatitude(), location.getLongitude());
        CaptureInfo current = pending;
        try {
            CaptureRequest.Builder request = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            request.addTarget(reader.getSurface());
            request.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
            int rotation = activity.getWindowManager().getDefaultDisplay().getRotation();
            request.set(CaptureRequest.JPEG_ORIENTATION, (sensorOrientation - rotation * 90 + 360) % 360);
            session.capture(request.build(), new CameraCaptureSession.CaptureCallback() {
                @Override public void onCaptureFailed(CameraCaptureSession session, CaptureRequest request,
                                                       CaptureFailure failure) {
                    if (pending == current) {
                        pending = null;
                        listener.onCameraError();
                    }
                }
            }, main);
            main.postDelayed(() -> {
                if (pending == current) {
                    pending = null;
                    listener.onCameraError();
                }
            }, 15000);
            return true;
        } catch (CameraAccessException | RuntimeException exception) {
            pending = null;
            listener.onCameraError();
            return false;
        }
    }

    private void imageAvailable(ImageReader source) {
        try (Image image = source.acquireNextImage()) {
            if (image == null) return;
            CaptureInfo info = pending;
            pending = null;
            if (info == null) return;
            ByteBuffer buffer = image.getPlanes()[0].getBuffer();
            byte[] jpeg = new byte[buffer.remaining()];
            buffer.get(jpeg);
            FILES.execute(() -> save(jpeg, info));
        } catch (RuntimeException exception) {
            pending = null;
            listener.onCameraError();
        }
    }

    private void save(byte[] jpeg, CaptureInfo info) {
        File directory = new File(activity.getFilesDir(), "captures");
        String name = UUID.randomUUID().toString();
        File photo = new File(directory, name + ".jpg");
        File metadata = new File(directory, name + ".json");
        try {
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Cannot create capture directory");
            try (FileOutputStream output = new FileOutputStream(photo)) { output.write(jpeg); }
            JSONObject json = new JSONObject();
            json.put("topic", "weather/sky-image");
            json.put("timestamp", info.timestamp().toString());
            json.put("latitude", info.latitude());
            json.put("longitude", info.longitude());
            json.put("image", photo.getName());
            try (FileOutputStream output = new FileOutputStream(metadata)) {
                output.write(json.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            main.post(() -> listener.onCaptureSaved(photo, info.timestamp(), info.latitude(), info.longitude()));
        } catch (IOException | JSONException exception) {
            // Keep incomplete captures from being treated as valid records.
            photo.delete();
            metadata.delete();
            main.post(listener::onCameraError);
        }
    }

    private void configureTransform() {
        int width = preview.getWidth(), height = preview.getHeight();
        if (width == 0 || height == 0 || previewSize == null) return;
        int rotation = activity.getWindowManager().getDefaultDisplay().getRotation();
        int angle = (sensorOrientation - rotation * 90 + 360) % 360;
        int bufferWidth = previewSize.getWidth(), bufferHeight = previewSize.getHeight();
        boolean swapped = angle == 90 || angle == 270;
        float scale = Math.max((float) width / (swapped ? bufferHeight : bufferWidth),
                (float) height / (swapped ? bufferWidth : bufferHeight));
        Matrix matrix = new Matrix();
        matrix.setScale((float) bufferWidth / width, (float) bufferHeight / height);
        matrix.postTranslate(-bufferWidth / 2f, -bufferHeight / 2f);
        matrix.postRotate(angle);
        matrix.postScale(scale, scale);
        matrix.postTranslate(width / 2f, height / 2f);
        preview.setTransform(matrix);
    }

    private void cameraFailed() {
        opening = false;
        close();
        if (active) listener.onCameraError();
    }

    private void close() {
        pending = null;
        listener.onCameraReady(false);
        if (session != null) { session.close(); session = null; }
        if (camera != null) { camera.close(); camera = null; }
        if (reader != null) { reader.close(); reader = null; }
        if (previewSurface != null) { previewSurface.release(); previewSurface = null; }
    }
}
