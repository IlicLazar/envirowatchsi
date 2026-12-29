package si.envirowatchsi.pora;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONException;
import org.json.JSONObject;

/** Sends a captured image to the sky analysis service. */
final class SkyAnalysisClient {
    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .callTimeout(60, TimeUnit.SECONDS).build();

    interface Listener {
        void onResult(double percentage, String cloudClass);
        void onError(String message);
    }

    private final String endpoint;

    SkyAnalysisClient(String endpoint) { this.endpoint = endpoint; }

    void analyze(File photo, Instant timestamp, double latitude, double longitude, Listener listener) {
        if (endpoint.isEmpty()) { listener.onError("Naslov storitve ni nastavljen."); return; }
        if (!photo.isFile() || photo.length() > MAX_IMAGE_BYTES) {
            listener.onError("Posnetek manjka ali presega 5 MiB."); return;
        }
        MultipartBody body = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("timestamp", timestamp.toString())
                .addFormDataPart("latitude", Double.toString(latitude))
                .addFormDataPart("longitude", Double.toString(longitude))
                .addFormDataPart("image", photo.getName(), RequestBody.create(photo, MediaType.get("image/jpeg")))
                .build();
        Request request;
        try {
            request = new Request.Builder().url(endpoint).post(body).build();
        } catch (IllegalArgumentException exception) {
            listener.onError("Naslov storitve ni veljaven."); return;
        }
        HTTP.newCall(request).enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException error) {
                listener.onError("Povezava s storitvijo ni uspela.");
            }

            @Override public void onResponse(Call call, Response response) {
                try (response) {
                    if (!response.isSuccessful()) {
                        listener.onError("Storitev je vrnila napako HTTP " + response.code() + ".");
                        return;
                    }
                    if (response.body() == null) throw new JSONException("Empty response");
                    JSONObject json = new JSONObject(response.body().string());
                    if (!"analyzed".equals(json.optString("status"))) {
                        listener.onError("Model za analizo še ni pripravljen.");
                        return;
                    }
                    double percentage = json.getDouble("cloud_percentage");
                    String cloudClass = json.getString("cloud_class");
                    if (!Double.isFinite(percentage) || percentage < 0 || percentage > 100
                            || cloudClass.isEmpty()) throw new JSONException("Invalid result");
                    listener.onResult(percentage, cloudClass);
                } catch (IOException | JSONException exception) {
                    listener.onError("Odgovor storitve ni veljaven.");
                }
            }
        });
    }
}
