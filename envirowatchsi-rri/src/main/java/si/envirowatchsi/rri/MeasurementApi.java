package si.envirowatchsi.rri;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class MeasurementApi {
    private static final String DEFAULT_URL = "http://68.210.201.189:3000";
    private static final Duration TIMEOUT = Duration.ofSeconds(6);

    enum Source {
        WEATHER("Vreme", "meteo", "temperature", "humidity", "windSpeed", "windDirection", "precipitation"),
        WATER("Vode", "hydro", "riverName", "waterLevel", "waterFlow"),
        AIR("Zrak", "air-quality", "pm10", "pm2_5", "o3", "co", "so2", "airQualityIndex"),
        MOBILE("Android", "mobile/measurements", "topic", "value", "cloudCover", "cloudClass"),
        SIMULATION("Simulacija", null, "cloudCover", "cloudClass");

        final String label;
        final String route;
        final List<String> fields;

        Source(String label, String route, String... fields) {
            this.label = label;
            this.route = route;
            this.fields = List.of(fields);
        }
    }

    record Measurement(String stationId, String stationName, double latitude, double longitude,
                       Instant measuredAt, Map<String, String> values) { }

    private final String baseUrl;
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(TIMEOUT)
            .build();

    MeasurementApi() {
        String configured = System.getenv("ENVIROWATCHSI_API_URL");
        baseUrl = configured == null || configured.isBlank()
                ? DEFAULT_URL : configured.strip().replaceAll("/+$", "");
    }

    List<Measurement> load(Source source) throws IOException, InterruptedException {
        URI endpoint = URI.create(baseUrl + "/api/" + source.route);
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(TIMEOUT)
                .header("Accept", "application/json").GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode());
        }
        return parse(source, response.body());
    }

    static List<Measurement> parse(Source source, String body) {
        JsonValue rows = new JsonReader().parse(body);
        if (!rows.isArray()) throw new IllegalArgumentException("Expected a JSON array");

        List<Measurement> measurements = new ArrayList<>();
        for (JsonValue row : rows) {
            if (!row.isObject()) continue;

            String stationName = row.getString("stationName", "").strip();
            String timestamp = row.getString("measuredAt", "");
            if (stationName.isEmpty() || timestamp.isEmpty()) continue;

            double latitude = number(row.get("latitude"));
            double longitude = number(row.get("longitude"));
            if (!validLocation(latitude, longitude)) {
                JsonValue location = row.get("location");
                JsonValue coordinates = location != null && location.isObject()
                        ? location.get("coordinates") : null;
                if (coordinates == null || !coordinates.isArray() || coordinates.size < 2) continue;
                longitude = number(coordinates.get(0));
                latitude = number(coordinates.get(1));
            }
            if (!validLocation(latitude, longitude)) continue;

            Instant measuredAt;
            try {
                measuredAt = Instant.parse(timestamp);
            } catch (DateTimeParseException ignored) {
                continue;
            }

            Map<String, String> values = new LinkedHashMap<>();
            for (String field : source.fields) {
                JsonValue value = row.get(field);
                if (value != null && (value.isNumber() || value.isString())) {
                    values.put(field, value.asString());
                }
            }
            if (source == Source.MOBILE && "weather/clouds".equals(values.get("topic"))) {
                String cloudClass = row.getString("cloudClass", "");
                JsonValue percentage = row.get("value");
                if (!cloudClass.isBlank() && percentage != null && percentage.isNumber()) {
                    values.remove("value");
                    values.put("cloudCover", String.format(Locale.ROOT, "%.1f %%", percentage.asDouble()));
                    values.put("cloudClass", switch (cloudClass) {
                        case "clear" -> "Jasno";
                        case "slightly_cloudy" -> "Malo oblačno";
                        case "partly_cloudy" -> "Delno oblačno";
                        case "mostly_cloudy" -> "Pretežno oblačno";
                        case "cloudy" -> "Oblačno";
                        default -> cloudClass;
                    });
                }
            }
            measurements.add(new Measurement(row.getString("stationId", ""), stationName,
                    latitude, longitude, measuredAt, Map.copyOf(values)));
        }
        return List.copyOf(measurements);
    }

    private static double number(JsonValue value) {
        return value != null && value.isNumber() ? value.asDouble() : Double.NaN;
    }

    private static boolean validLocation(double latitude, double longitude) {
        return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }
}
