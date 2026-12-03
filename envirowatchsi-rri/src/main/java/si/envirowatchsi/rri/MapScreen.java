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
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

final class MapScreen extends ScreenAdapter {
    private static final int ZOOM = 7;
    private static final int TILE_SIZE = 256;
    private static final int TILE_COUNT = 3;
    private static final double SLOVENIA_LATITUDE = 46.15;
    private static final double SLOVENIA_LONGITUDE = 15.0;

    private final Texture[][] tiles = new Texture[TILE_COUNT][TILE_COUNT];
    private final SpriteBatch batch = new SpriteBatch();
    private final BitmapFont font = new BitmapFont();
    private final OrthographicCamera camera = new OrthographicCamera();
    private static final float MIN_ZOOM = 0.25f;
    private static final float MAX_ZOOM = 2f;
    private final Vector3 beforeZoom = new Vector3();
    private final Vector3 afterZoom = new Vector3();
    private final InputAdapter mapInput = new InputAdapter() {
        private boolean dragging;
        private int lastX;
        private int lastY;

        @Override
        public boolean touchDown(int screenX, int screenY, int pointer, int button) {
            if (pointer != 0 || button != Input.Buttons.LEFT) return false;
            dragging = true;
            lastX = screenX;
            lastY = screenY;
            return true;
        }

        @Override
        public boolean touchDragged(int screenX, int screenY, int pointer) {
            if (!dragging || pointer != 0) return false;
            camera.translate(-(screenX - lastX) * camera.zoom,
                    (screenY - lastY) * camera.zoom);
            lastX = screenX;
            lastY = screenY;
            camera.update();
            return true;
        }

        @Override
        public boolean touchUp(int screenX, int screenY, int pointer, int button) {
            if (pointer != 0 || button != Input.Buttons.LEFT) return false;
            dragging = false;
            return true;
        }

        @Override
        public boolean scrolled(float amountX, float amountY) {
            beforeZoom.set(Gdx.input.getX(), Gdx.input.getY(), 0);
            camera.unproject(beforeZoom);
            camera.zoom = MathUtils.clamp(camera.zoom * (float) Math.pow(1.15, amountY),
                    MIN_ZOOM, MAX_ZOOM);
            camera.update();
            afterZoom.set(Gdx.input.getX(), Gdx.input.getY(), 0);
            camera.unproject(afterZoom);
            camera.translate(beforeZoom.x - afterZoom.x, beforeZoom.y - afterZoom.y);
            camera.update();
            return true;
        }
    };
    private int firstTileX;
    private int firstTileY;

    MapScreen() {
        int centerX = tileX(SLOVENIA_LONGITUDE, ZOOM);
        int centerY = tileY(SLOVENIA_LATITUDE, ZOOM);
        firstTileX = centerX - TILE_COUNT / 2;
        firstTileY = centerY - TILE_COUNT / 2;

        for (int row = 0; row < TILE_COUNT; row++) {
            for (int column = 0; column < TILE_COUNT; column++) {
                tiles[row][column] = loadTile(firstTileX + column, firstTileY + row);
            }
        }
        font.setColor(Color.DARK_GRAY);
        camera.position.set(TILE_SIZE * TILE_COUNT / 2f, TILE_SIZE * TILE_COUNT / 2f, 0);
        camera.zoom = TILE_SIZE * TILE_COUNT / (float) Math.min(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(mapInput);
    }

    @Override
    public void hide() {
        if (Gdx.input.getInputProcessor() == mapInput) Gdx.input.setInputProcessor(null);
    }

    @Override
    public void resize(int width, int height) {
        camera.viewportWidth = width;
        camera.viewportHeight = height;
        camera.update();
    }

    @Override
    public void render(float delta) {
        ScreenUtils.clear(0.93f, 0.95f, 0.94f, 1f);

        camera.update();
        batch.setProjectionMatrix(camera.combined);
        batch.begin();

        for (int row = 0; row < TILE_COUNT; row++) {
            for (int column = 0; column < TILE_COUNT; column++) {
                Texture tile = tiles[row][column];
                if (tile != null) {
                    batch.draw(tile, column * TILE_SIZE,
                            (TILE_COUNT - row - 1) * TILE_SIZE, TILE_SIZE, TILE_SIZE);
                }
            }
        }

        batch.end();

        batch.getProjectionMatrix().setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        batch.begin();
        font.draw(batch, "(C) OpenStreetMap contributors", 8f, 18f);
        batch.end();
    }

    private static Texture loadTile(int x, int y) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("https://tile.openstreetmap.org/" + ZOOM + "/" + x + "/" + y + ".png");
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestProperty("User-Agent", "EnviroWatchSI/1.0 (educational desktop map)");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            try (java.io.InputStream input = connection.getInputStream()) {
                byte[] image = input.readAllBytes();
                Pixmap pixmap = new Pixmap(image, 0, image.length);
                try {
                    return new Texture(pixmap);
                } finally {
                    pixmap.dispose();
                }
            }
        } catch (IOException exception) {
            Gdx.app.error("MapScreen", "Could not load map tile " + ZOOM + "/" + x + "/" + y, exception);
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static int tileX(double longitude, int zoom) {
        return (int) Math.floor((longitude + 180d) / 360d * (1 << zoom));
    }

    private static int tileY(double latitude, int zoom) {
        double latitudeRadians = Math.toRadians(latitude);
        return (int) Math.floor((1d - Math.log(Math.tan(latitudeRadians)
                + 1d / Math.cos(latitudeRadians)) / Math.PI) / 2d * (1 << zoom));
    }

    @Override
    public void dispose() {
        for (Texture[] row : tiles) {
            for (Texture tile : row) {
                if (tile != null) {
                    tile.dispose();
                }
            }
        }
        font.dispose();
        batch.dispose();
    }
}
