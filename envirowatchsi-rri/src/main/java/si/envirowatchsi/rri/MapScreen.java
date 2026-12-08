package si.envirowatchsi.rri;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ScreenUtils;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class MapScreen extends ScreenAdapter {
    private static final int BASE_ZOOM = 7;
    private static final int TILE_SIZE = 256;
    private static final int MIN_TILE_ZOOM = 6;
    private static final int MAX_TILE_ZOOM = 14;
    private static final float MIN_CAMERA_ZOOM = 0.02f;
    private static final float WORLD_SIZE = TILE_SIZE * (1 << BASE_ZOOM);
    private static final float WEST = worldX(11.5);
    private static final float EAST = worldX(18.5);
    private static final float SOUTH = worldY(44.3);
    private static final float NORTH = worldY(47.8);

    private final SpriteBatch batch = new SpriteBatch();
    private final BitmapFont font = new BitmapFont();
    private final OrthographicCamera camera = new OrthographicCamera();
    private final Vector3 beforeZoom = new Vector3();
    private final Vector3 afterZoom = new Vector3();
    private final Map<TileKey, Texture> tiles = new HashMap<>();
    private final Set<TileKey> requested = new HashSet<>();
    private final Map<TileKey, Long> failedUntil = new HashMap<>();
    private final ExecutorService downloader = Executors.newFixedThreadPool(3);
    private final ExecutorService measurementLoader = Executors.newFixedThreadPool(3);
    private final Map<MeasurementApi.Source, List<MeasurementApi.Measurement>> measurements =
            new EnumMap<>(MeasurementApi.Source.class);
    private final Set<MeasurementApi.Source> failedMeasurements = new HashSet<>();
    private boolean measurementsRequested;
    private Set<TileKey> visible = new HashSet<>();
    private boolean disposed;
    private boolean initialized;
    private float maxCameraZoom;

    private final InputAdapter mapInput = new InputAdapter() {
        private boolean dragging;
        private int lastX, lastY;

        @Override
        public boolean touchDown(int x, int y, int pointer, int button) {
            if (pointer != 0 || button != Input.Buttons.LEFT) return false;
            dragging = true;
            lastX = x;
            lastY = y;
            return true;
        }

        @Override
        public boolean touchDragged(int x, int y, int pointer) {
            if (!dragging || pointer != 0) return false;
            camera.translate(-(x - lastX) * camera.zoom, (y - lastY) * camera.zoom);
            lastX = x;
            lastY = y;
            constrainCamera();
            return true;
        }

        @Override
        public boolean touchUp(int x, int y, int pointer, int button) {
            if (pointer != 0 || button != Input.Buttons.LEFT) return false;
            dragging = false;
            return true;
        }

        @Override
        public boolean scrolled(float amountX, float amountY) {
            beforeZoom.set(Gdx.input.getX(), Gdx.input.getY(), 0);
            camera.unproject(beforeZoom);
            camera.zoom = MathUtils.clamp(camera.zoom * (float) Math.pow(1.15, amountY),
                    MIN_CAMERA_ZOOM, maxCameraZoom);
            camera.update();
            afterZoom.set(Gdx.input.getX(), Gdx.input.getY(), 0);
            camera.unproject(afterZoom);
            camera.translate(beforeZoom.x - afterZoom.x, beforeZoom.y - afterZoom.y);
            constrainCamera();
            return true;
        }
    };

    MapScreen() {
        font.setColor(Color.DARK_GRAY);
        camera.position.set(worldX(15.0), worldY(46.15), 0);
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(mapInput);
        if (!measurementsRequested) {
            measurementsRequested = true;
            MeasurementApi api = new MeasurementApi();
            for (MeasurementApi.Source source : MeasurementApi.Source.values()) {
                measurementLoader.execute(() -> loadMeasurements(api, source));
            }
        }
    }

    private void loadMeasurements(MeasurementApi api, MeasurementApi.Source source) {
        try {
            List<MeasurementApi.Measurement> loaded = api.load(source);
            Gdx.app.postRunnable(() -> {
                if (disposed) return;
                measurements.put(source, loaded);
                Gdx.app.log("MeasurementApi", source.label + ": " + loaded.size() + " meritev");
            });
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException exception) {
            Gdx.app.postRunnable(() -> {
                if (disposed) return;
                failedMeasurements.add(source);
                Gdx.app.error("MeasurementApi", "Napaka pri nalaganju: " + source.label, exception);
            });
        }
    }

    private String measurementStatus(MeasurementApi.Source source) {
        if (failedMeasurements.contains(source)) return source.label + ": napaka";
        List<MeasurementApi.Measurement> loaded = measurements.get(source);
        return source.label + ": " + (loaded == null ? "nalaganje ..." : loaded.size() + " meritev");
    }

    @Override
    public void hide() {
        if (Gdx.input.getInputProcessor() == mapInput) Gdx.input.setInputProcessor(null);
    }

    @Override
    public void resize(int width, int height) {
        if (width <= 0 || height <= 0) return;
        camera.viewportWidth = width;
        camera.viewportHeight = height;
        maxCameraZoom = Math.max((EAST - WEST) / width, (NORTH - SOUTH) / height);
        maxCameraZoom = Math.max(MIN_CAMERA_ZOOM, maxCameraZoom);
        if (!initialized) {
            camera.zoom = Math.min(maxCameraZoom, Math.max((worldX(16.8) - worldX(13.2)) / width,
                    (worldY(46.95) - worldY(45.35)) / height));
            initialized = true;
        } else {
            camera.zoom = MathUtils.clamp(camera.zoom, MIN_CAMERA_ZOOM, maxCameraZoom);
        }
        constrainCamera();
    }

    private void constrainCamera() {
        float halfWidth = camera.viewportWidth * camera.zoom / 2f;
        float halfHeight = camera.viewportHeight * camera.zoom / 2f;
        camera.position.x = clampCenter(camera.position.x, WEST, EAST, halfWidth);
        camera.position.y = clampCenter(camera.position.y, SOUTH, NORTH, halfHeight);
        camera.update();
    }

    private static float clampCenter(float value, float min, float max, float halfView) {
        if (2 * halfView >= max - min) return (min + max) / 2f;
        return MathUtils.clamp(value, min + halfView, max - halfView);
    }

    @Override
    public void render(float delta) {
        ScreenUtils.clear(0.93f, 0.95f, 0.94f, 1f);
        camera.update();
        int zoom = MathUtils.clamp(Math.round(BASE_ZOOM - (float) (Math.log(camera.zoom) / Math.log(2))),
                MIN_TILE_ZOOM, MAX_TILE_ZOOM);
        float tileWorldSize = TILE_SIZE * (float) Math.pow(2, BASE_ZOOM - zoom);
        int tileCount = 1 << zoom;
        float left = camera.position.x - camera.viewportWidth * camera.zoom / 2f;
        float right = camera.position.x + camera.viewportWidth * camera.zoom / 2f;
        float bottom = camera.position.y - camera.viewportHeight * camera.zoom / 2f;
        float top = camera.position.y + camera.viewportHeight * camera.zoom / 2f;
        int minX = Math.max(0, (int) Math.floor(left / tileWorldSize));
        int maxX = Math.min(tileCount - 1, (int) Math.floor(right / tileWorldSize));
        int minY = Math.max(0, (int) Math.floor((WORLD_SIZE - top) / tileWorldSize));
        int maxY = Math.min(tileCount - 1, (int) Math.floor((WORLD_SIZE - bottom) / tileWorldSize));

        Set<TileKey> nextVisible = new HashSet<>();
        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) nextVisible.add(new TileKey(zoom, x, y));
        }
        visible = nextVisible;
        Iterator<Map.Entry<TileKey, Texture>> iterator = tiles.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<TileKey, Texture> entry = iterator.next();
            if (!visible.contains(entry.getKey())) {
                entry.getValue().dispose();
                iterator.remove();
            }
        }
        failedUntil.keySet().retainAll(visible);
        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        for (TileKey key : visible) {
            Texture tile = tiles.get(key);
            if (tile != null) {
                batch.draw(tile, key.x * tileWorldSize,
                        WORLD_SIZE - (key.y + 1) * tileWorldSize, tileWorldSize, tileWorldSize);
            } else {
                requestTile(key);
            }
        }
        batch.end();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        batch.begin();
        font.draw(batch, "(C) OpenStreetMap contributors", 8f, 18f);
        float statusY = Gdx.graphics.getHeight() - 8f;
        for (MeasurementApi.Source source : MeasurementApi.Source.values()) {
            font.draw(batch, measurementStatus(source), 8f, statusY);
            statusY -= font.getLineHeight();
        }
        batch.end();
    }

    private void requestTile(TileKey key) {
        if (requested.contains(key) || System.currentTimeMillis() < failedUntil.getOrDefault(key, 0L)) return;
        requested.add(key);
        downloader.execute(() -> {
            byte[] data = downloadTile(key);
            Gdx.app.postRunnable(() -> {
                requested.remove(key);
                if (disposed || !visible.contains(key)) return;
                if (data == null) {
                    failedUntil.put(key, System.currentTimeMillis() + 10000);
                    return;
                }
                try {
                    Pixmap pixmap = new Pixmap(data, 0, data.length);
                    try {
                        tiles.put(key, new Texture(pixmap));
                    } finally {
                        pixmap.dispose();
                    }
                } catch (RuntimeException exception) {
                    Gdx.app.error("MapScreen", "Could not decode map tile " + key, exception);
                    failedUntil.put(key, System.currentTimeMillis() + 10000);
                }
            });
        });
    }

    private static byte[] downloadTile(TileKey key) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("https://tile.openstreetmap.org/" + key.zoom + "/" + key.x + "/" + key.y + ".png");
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestProperty("User-Agent", "EnviroWatchSI/1.0 (educational desktop map)");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            try (java.io.InputStream input = connection.getInputStream()) {
                return input.readAllBytes();
            }
        } catch (IOException exception) {
            Gdx.app.error("MapScreen", "Could not load map tile " + key, exception);
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static float worldX(double longitude) {
        return (float) ((longitude + 180d) / 360d * WORLD_SIZE);
    }

    private static float worldY(double latitude) {
        double radians = Math.toRadians(latitude);
        double y = (1d - Math.log(Math.tan(radians) + 1d / Math.cos(radians)) / Math.PI) / 2d;
        return (float) ((1d - y) * WORLD_SIZE);
    }

    @Override
    public void dispose() {
        disposed = true;
        downloader.shutdownNow();
        measurementLoader.shutdownNow();
        for (Texture tile : tiles.values()) tile.dispose();
        tiles.clear();
        font.dispose();
        batch.dispose();
    }

    private record TileKey(int zoom, int x, int y) { }
}
