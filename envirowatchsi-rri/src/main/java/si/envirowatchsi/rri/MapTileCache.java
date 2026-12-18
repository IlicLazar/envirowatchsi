package si.envirowatchsi.rri;

import com.badlogic.gdx.Gdx;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Properties;

final class MapTileCache {
    private static final long DEFAULT_TTL = Duration.ofDays(7).toMillis();
    private final Path directory = Path.of(System.getProperty("user.home"), ".envirowatchsi", "map-tiles");

    byte[] load(int zoom, int x, int y) {
        Path tile = directory.resolve(Integer.toString(zoom)).resolve(Integer.toString(x)).resolve(y + ".png");
        Path metadata = tile.resolveSibling(y + ".properties");
        byte[] cached = readTile(tile);
        Properties headers = readMetadata(metadata);
        long now = System.currentTimeMillis();
        if (cached != null && parseLong(headers.getProperty("expires"), 0) > now) return cached;

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create("https://tile.openstreetmap.org/" + zoom + "/" + x + "/" + y + ".png")
                    .toURL().openConnection();
            connection.setRequestProperty("User-Agent", "EnviroWatchSI/1.0 (educational desktop map)");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            if (cached != null) {
                String etag = headers.getProperty("etag");
                String modified = headers.getProperty("modified");
                if (etag != null) connection.setRequestProperty("If-None-Match", etag);
                if (modified != null) connection.setRequestProperty("If-Modified-Since", modified);
            }
            int status = connection.getResponseCode();
            byte[] data;
            if (status == HttpURLConnection.HTTP_NOT_MODIFIED && cached != null) {
                data = cached;
            } else if (status == HttpURLConnection.HTTP_OK) {
                try (InputStream input = connection.getInputStream()) {
                    data = input.readAllBytes();
                }
                if (!isPng(data)) throw new IOException("Response is not a PNG image");
            } else {
                throw new IOException("HTTP status " + status);
            }

            String control = connection.getHeaderField("Cache-Control");
            if (control != null && control.toLowerCase(java.util.Locale.ROOT).contains("no-store")) {
                invalidate(zoom, x, y);
                return data;
            }
            long expires = expiry(connection, control, now);
            if (status == HttpURLConnection.HTTP_OK) headers.clear();
            headers.setProperty("expires", Long.toString(expires));
            updateHeader(headers, "etag", connection.getHeaderField("ETag"));
            updateHeader(headers, "modified", connection.getHeaderField("Last-Modified"));
            try {
                if (status != HttpURLConnection.HTTP_NOT_MODIFIED) writeAtomically(tile, data);
                Files.createDirectories(metadata.getParent());
                try (OutputStream output = Files.newOutputStream(metadata)) {
                    headers.store(output, null);
                }
            } catch (IOException exception) {
                Gdx.app.error("MapTileCache", "Could not save tile " + tile, exception);
            }
            return data;
        } catch (IOException exception) {
            if (cached == null) Gdx.app.error("MapTileCache", "Could not download tile " + zoom + "/" + x + "/" + y, exception);
            return cached;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    void invalidate(int zoom, int x, int y) {
        Path folder = directory.resolve(Integer.toString(zoom)).resolve(Integer.toString(x));
        try {
            Files.deleteIfExists(folder.resolve(y + ".png"));
            Files.deleteIfExists(folder.resolve(y + ".properties"));
        } catch (IOException exception) {
            Gdx.app.error("MapTileCache", "Could not remove tile from cache", exception);
        }
    }

    private static long expiry(HttpURLConnection connection, String control, long now) {
        if (control != null) {
            for (String directive : control.toLowerCase(java.util.Locale.ROOT).split(",")) {
                String value = directive.trim();
                if (value.equals("no-cache")) return now;
                if (value.startsWith("max-age=")) {
                    long seconds = parseLong(value.substring(8).replace("\"", ""), -1);
                    long age = parseLong(connection.getHeaderField("Age"), 0);
                    if (seconds >= 0 && seconds <= Long.MAX_VALUE / 1000 - now / 1000) {
                        return now + Math.max(0, seconds - age) * 1000;
                    }
                }
            }
        }
        return connection.getHeaderFieldDate("Expires", now + DEFAULT_TTL);
    }

    private static byte[] readTile(Path path) {
        try {
            if (!Files.isRegularFile(path)) return null;
            byte[] data = Files.readAllBytes(path);
            return isPng(data) ? data : null;
        } catch (IOException exception) {
            return null;
        }
    }

    private static boolean isPng(byte[] data) {
        return data.length >= 8 && (data[0] & 255) == 137 && data[1] == 80 && data[2] == 78 && data[3] == 71
                && data[4] == 13 && data[5] == 10 && data[6] == 26 && data[7] == 10;
    }

    private static Properties readMetadata(Path path) {
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(path)) {
            properties.load(input);
        } catch (IOException exception) {
            // A tile without metadata is revalidated on the next request.
        }
        return properties;
    }

    private static void updateHeader(Properties properties, String key, String value) {
        if (value != null) properties.setProperty(key, value);
    }

    private static long parseLong(String value, long fallback) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private static void writeAtomically(Path path, byte[] data) throws IOException {
        Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(path.getParent(), "tile-", ".tmp");
        try {
            Files.write(temporary, data);
            try {
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
