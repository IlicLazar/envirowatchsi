package si.envirowatchsi.pora;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public final class MeasurementUploadClient {
    private static final MediaType JPEG = MediaType.get("image/jpeg");
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build();

    private final HttpUrl endpoint;

    public MeasurementUploadClient(String endpoint) {
        this.endpoint = HttpUrl.get(endpoint);
    }

    public record Capture(String topic, Instant timestamp, double latitude, double longitude) {
        public Capture {
            if (topic == null || topic.isBlank()) throw new IllegalArgumentException("Topic is required");
            Objects.requireNonNull(timestamp, "Timestamp is required");
            if (!Double.isFinite(latitude) || Math.abs(latitude) > 90
                    || !Double.isFinite(longitude) || Math.abs(longitude) > 180) {
                throw new IllegalArgumentException("Invalid capture coordinates");
            }
        }
    }

    public record Result(int statusCode, String body, IOException error) {
        public boolean successful() {
            return error == null && statusCode >= 200 && statusCode < 300;
        }
    }

    public Call uploadPhoto(Capture capture, File photo, Consumer<Result> callback) {
        return send(form(capture).addFormDataPart("simulated", "false")
                .addFormDataPart("image", photo.getName(), RequestBody.create(photo, JPEG)), callback);
    }

    public Call uploadSimulation(Capture capture, double value, Consumer<Result> callback) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("Simulation value must be finite");
        return send(form(capture).addFormDataPart("simulated", "true")
                .addFormDataPart("value", Double.toString(value)), callback);
    }

    private static MultipartBody.Builder form(Capture capture) {
        return new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("topic", capture.topic())
                .addFormDataPart("timestamp", capture.timestamp().toString())
                .addFormDataPart("latitude", Double.toString(capture.latitude()))
                .addFormDataPart("longitude", Double.toString(capture.longitude()));
    }

    private Call send(MultipartBody.Builder form, Consumer<Result> callback) {
        Request request = new Request.Builder().url(endpoint).header("Accept", "application/json")
                .post(form.build()).build();
        Call call = HTTP.newCall(request);
        call.enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException exception) {
                callback.accept(new Result(0, "", exception));
            }

            @Override
            public void onResponse(Call call, Response response) {
                Result result;
                try (Response closed = response) {
                    ResponseBody body = closed.body();
                    result = new Result(closed.code(), body == null ? "" : body.string(), null);
                } catch (IOException exception) {
                    result = new Result(response.code(), "", exception);
                }
                callback.accept(result);
            }
        });
        return call;
    }
}
