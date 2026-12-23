package si.envirowatchsi.rri;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.ScreenAdapter;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.Align;

import java.io.IOException;
import java.text.Normalizer;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

final class MapScreen extends ScreenAdapter {
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
            .withZone(ZoneId.of("Europe/Ljubljana"));
    private static final float FILTER_LEFT = 16f;
    private static final float FILTER_TOP = 16f;
    private static final float FILTER_WIDTH = 242f;
    private static final float FILTER_HEADER_HEIGHT = 54f;
    private static final float FILTER_ROW_HEIGHT = 39f;
    private static final float FILTER_BOTTOM_PADDING = 9f;
    private static final float SEARCH_FIELD_HEIGHT = 36f;
    private static final float SEARCH_ROW_HEIGHT = 32f;
    private static final float THEME_BUTTON_WIDTH = 145f;
    private static final float THEME_BUTTON_HEIGHT = 36f;
    private static final float THEME_BUTTON_MARGIN = 16f;
    private static final Color DARK_PANEL = Color.valueOf("263634ff");
    private static final Color DARK_TEXT = Color.valueOf("edf5f0ff");
    private static final Color DARK_MUTED = Color.valueOf("b5c9bfff");
    private static final Color DARK_BORDER = Color.valueOf("425752ff");
    private static final Color DARK_HIGHLIGHT = Color.valueOf("355b4cff");
    private static final Color LIGHT_HIGHLIGHT = Color.valueOf("e3f2e8ff");
    private static final Color DARK_WEATHER = Color.valueOf("ffc46aff");
    private static final Color DARK_WATER = Color.valueOf("83baffff");
    private static final Color DARK_AIR = Color.valueOf("89d5a2ff");
    private static final Color DARK_MOBILE = Color.valueOf("76d3d2ff");
    private static final int MAX_SEARCH_RESULTS = 6;
    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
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
    private final ShapeRenderer shapes = new ShapeRenderer();
    private final Matrix4 screenProjection = new Matrix4();
    private final Vector3 markerPosition = new Vector3();
    private static final float MARKER_RADIUS = 7f;
    private static final long REFRESH_INTERVAL = TimeUnit.SECONDS.toNanos(30);
    private static final long PULSE_DURATION = TimeUnit.MILLISECONDS.toNanos(900);
    private final BitmapFont font = createFont(15);
    private final DslMapLayer dslLayer = DslMapLayer.load(System.getenv("ENVIROWATCHSI_DSL_FILE"));
    private final BitmapFont smallFont = createFont(13);
    private final OrthographicCamera camera = new OrthographicCamera();
    private final Preferences preferences = Gdx.app.getPreferences("envirowatchsi-map");
    private final Vector3 beforeZoom = new Vector3();
    private final Vector3 afterZoom = new Vector3();
    private final Map<TileKey, Texture> tiles = new HashMap<>();
    private final Set<TileKey> requested = new HashSet<>();
    private final Map<TileKey, Long> failedUntil = new HashMap<>();
    private final MapTileCache tileCache = new MapTileCache();
    private final ExecutorService downloader = Executors.newFixedThreadPool(3);
    private final ExecutorService measurementLoader = Executors.newFixedThreadPool(3);
    private final Map<MeasurementApi.Source, List<MeasurementApi.Measurement>> measurements =
            new EnumMap<>(MeasurementApi.Source.class);
    private final Set<MeasurementApi.Source> failedMeasurements = new HashSet<>();
    private final Set<MeasurementApi.Source> activeSources = EnumSet.allOf(MeasurementApi.Source.class);
    private final Set<MeasurementApi.Source> loadingMeasurements = EnumSet.noneOf(MeasurementApi.Source.class);
    private final MeasurementApi measurementApi = new MeasurementApi();
    private long nextRefresh = System.nanoTime();
    private final List<StationMarker> markers = new ArrayList<>();
    private StationMarker selectedMarker;
    private final StringBuilder searchQuery = new StringBuilder();
    private List<StationMarker> searchResults = List.of();
    private boolean searchFocused;
    private int searchSelection;
    private Set<TileKey> visible = new HashSet<>();
    private boolean disposed;
    private boolean initialized;
    private boolean darkMode;
    private static final List<Integer> CLOUD_PRESETS = List.of(5, 25, 55, 80, 95);
    private static final List<Integer> SCENARIO_DURATIONS = List.of(5, 10, 20, 30);
    private static final float SCENARIO_WIDTH = 260f;
    private static final float SCENARIO_ROW_HEIGHT = 32f;

    private int cloudScenarioIndex;
    private boolean scenarioPanelOpen;
    private int initialPreset;
    private int targetPreset = 4;
    private int durationPreset = 1;
    private CloudCoverScenario runningScenario;
    private int scenarioValue;
    private String scenarioStatus = "Pripravljeno";
    private float maxCameraZoom;

    private final InputAdapter mapInput = new InputAdapter() {
        private boolean dragging;
        private int lastX, lastY;
        private int startX, startY;
        private boolean moved;
        private boolean pressedSearch;
        private boolean pressedTheme;
        private boolean pressedSimulation;
        private int pressedScenarioRow = -1;

        @Override
        public boolean keyDown(int keycode) {
            return searchFocused && handleSearchKey(keycode);
        }

        @Override
        public boolean keyTyped(char character) {
            if (!searchFocused || Character.isISOControl(character)) return false;
            if (searchQuery.length() < 80) {
                searchQuery.append(character);
                searchSelection = 0;
                updateSearchResults();
            }
            return true;
        }
        private MeasurementApi.Source pressedFilter;

        @Override
        public boolean touchDown(int x, int y, int pointer, int button) {
            if (pointer != 0 || button != Input.Buttons.LEFT) return false;
            pressedScenarioRow = scenarioRowAt(x, y);
            if (pressedScenarioRow >= 0) {
                searchFocused = false;
                return true;
            }
            pressedSimulation = inSimulationButton(x, y);
            if (pressedSimulation) {
                searchFocused = false;
                return true;
            }
            pressedTheme = inThemeButton(x, y);
            if (pressedTheme) {
                searchFocused = false;
                return true;
            }
            pressedSearch = inSearchPanel(x, y);
            if (pressedSearch) {
                if (!searchFocused) searchSelection = 0;
                searchFocused = true;
                return true;
            }
            searchFocused = false;
            pressedFilter = filterAt(x, y);
            if (pressedFilter != null) return true;
            dragging = true;
            lastX = startX = x;
            lastY = startY = y;
            moved = false;
            return true;
        }

        @Override
        public boolean touchDragged(int x, int y, int pointer) {
            if ((pressedScenarioRow >= 0 || pressedSimulation || pressedTheme || pressedSearch || pressedFilter != null) && pointer == 0) return true;
            if (!dragging || pointer != 0) return false;
            if (Math.abs(x - startX) > 4 || Math.abs(y - startY) > 4) moved = true;
            camera.translate(-(x - lastX) * camera.zoom, (y - lastY) * camera.zoom);
            lastX = x;
            lastY = y;
            constrainCamera();
            return true;
        }

        @Override
        public boolean touchUp(int x, int y, int pointer, int button) {
            if (pointer != 0 || button != Input.Buttons.LEFT) return false;
            if (pressedScenarioRow >= 0) {
                int row = pressedScenarioRow;
                pressedScenarioRow = -1;
                if (row == scenarioRowAt(x, y)) chooseScenarioRow(row);
                return true;
            }
            if (pressedSimulation) {
                pressedSimulation = false;
                if (inSimulationButton(x, y)) advanceCloudSimulation();
                return true;
            }
            if (pressedTheme) {
                pressedTheme = false;
                if (inThemeButton(x, y)) toggleTheme();
                return true;
            }
            if (pressedSearch) {
                pressedSearch = false;
                if (inSearchPanel(x, y) && y >= searchTop() + SEARCH_FIELD_HEIGHT) {
                    int index = (int) ((y - searchTop() - SEARCH_FIELD_HEIGHT) / SEARCH_ROW_HEIGHT);
                    selectSearchResult(index);
                }
                return true;
            }
            if (pressedFilter != null) {
                if (pressedFilter == filterAt(x, y)) toggleFilter(pressedFilter);
                pressedFilter = null;
                return true;
            }
            dragging = false;
            if (!moved) selectMarker(x, y);
            saveMapSettings();
            return true;
        }

        @Override
        public boolean scrolled(float amountX, float amountY) {
            if (scenarioRowAt(Gdx.input.getX(), Gdx.input.getY()) >= 0
                    || inSimulationButton(Gdx.input.getX(), Gdx.input.getY())
                    || inThemeButton(Gdx.input.getX(), Gdx.input.getY())
                    || inSearchPanel(Gdx.input.getX(), Gdx.input.getY())) return true;
            beforeZoom.set(Gdx.input.getX(), Gdx.input.getY(), 0);
            camera.unproject(beforeZoom);
            camera.zoom = MathUtils.clamp(camera.zoom * (float) Math.pow(1.15, amountY),
                    MIN_CAMERA_ZOOM, maxCameraZoom);
            camera.update();
            afterZoom.set(Gdx.input.getX(), Gdx.input.getY(), 0);
            camera.unproject(afterZoom);
            camera.translate(beforeZoom.x - afterZoom.x, beforeZoom.y - afterZoom.y);
            constrainCamera();
            saveMapSettings();
            return true;
        }
    };

    private static BitmapFont createFont(int size) {
        FreeTypeFontGenerator generator = new FreeTypeFontGenerator(Gdx.files.classpath("fonts/DejaVuSans.ttf"));
        try {
            FreeTypeFontGenerator.FreeTypeFontParameter parameters = new FreeTypeFontGenerator.FreeTypeFontParameter();
            parameters.size = size;
            parameters.characters = FreeTypeFontGenerator.DEFAULT_CHARS + "\u010D\u0107\u017E\u0161\u0111\u010C\u0106\u017D\u0160\u0110";
            return generator.generateFont(parameters);
        } finally {
            generator.dispose();
        }
    }

    MapScreen() {
        font.setColor(Color.DARK_GRAY);
        darkMode = preferences.getBoolean("theme.dark", false);
        float x = preferences.getFloat("map.x", worldX(15.0));
        float y = preferences.getFloat("map.y", worldY(46.15));
        camera.position.set(Float.isFinite(x) ? x : worldX(15.0),
                Float.isFinite(y) ? y : worldY(46.15), 0);
        for (MeasurementApi.Source source : MeasurementApi.Source.values()) {
            if (!preferences.getBoolean("filter." + source.name(), true)) activeSources.remove(source);
        }
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(mapInput);
    }

    private void refreshMeasurements(long now) {
        if (now - nextRefresh < 0) return;
        nextRefresh = now + REFRESH_INTERVAL;
        for (MeasurementApi.Source source : MeasurementApi.Source.values()) {
            if (source.route != null && loadingMeasurements.add(source)) {
                measurementLoader.execute(() -> loadMeasurements(source));
            }
        }
    }

    private void loadMeasurements(MeasurementApi.Source source) {
        try {
            List<MeasurementApi.Measurement> loaded = measurementApi.load(source);
            Gdx.app.postRunnable(() -> {
                if (disposed) return;
                loadingMeasurements.remove(source);
                if (failedMeasurements.remove(source) || !measurements.containsKey(source)) {
                    Gdx.app.log("MeasurementApi", "Loaded " + loaded.size() + " measurements: " + source.label);
                }
                measurements.put(source, loaded);
                updateMarkers(source, loaded);
            });
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException exception) {
            Gdx.app.postRunnable(() -> {
                if (disposed) return;
                loadingMeasurements.remove(source);
                if (failedMeasurements.add(source)) {
                    Gdx.app.error("MeasurementApi", "Napaka pri nalaganju: " + source.label, exception);
                }
            });
        }
    }

    private void updateMarkers(MeasurementApi.Source source, List<MeasurementApi.Measurement> loaded) {
        Map<String, MeasurementApi.Measurement> latest = new HashMap<>();
        for (MeasurementApi.Measurement measurement : loaded) {
            String key = measurement.stationId().isBlank()
                    ? measurement.stationName() + ":" + measurement.latitude() + ":" + measurement.longitude()
                    : measurement.stationId();
            MeasurementApi.Measurement previous = latest.get(key);
            if (previous == null || measurement.measuredAt().isAfter(previous.measuredAt())) {
                latest.put(key, measurement);
            }
        }
        Map<String, StationMarker> previousMarkers = new HashMap<>();
        for (StationMarker marker : markers) {
            if (marker.source() == source) previousMarkers.put(marker.stationKey(), marker);
        }
        markers.removeIf(marker -> marker.source() == source);

        String selectedKey = null;
        if (selectedMarker != null && selectedMarker.source() == source) {
            selectedKey = selectedMarker.stationKey();
            selectedMarker = null;
        }
        long now = System.nanoTime();
        for (var entry : latest.entrySet()) {
            String key = entry.getKey();
            MeasurementApi.Measurement measurement = entry.getValue();
            StationMarker previous = previousMarkers.get(key);
            long pulseEnd = now;
            if (previous != null) {
                pulseEnd = previous.measurement().values().equals(measurement.values())
                        ? previous.pulseEnd() : now + PULSE_DURATION;
            }
            StationMarker marker = new StationMarker(source, key, measurement, pulseEnd);
            markers.add(marker);
            if (key.equals(selectedKey)) selectedMarker = marker;
        }
        updateSearchResults();
    }

    private static String normalizeSearch(String text) {
        String decomposed = Normalizer.normalize(text.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return DIACRITICS.matcher(decomposed).replaceAll("");
    }

    private void updateSearchResults() {
        String query = normalizeSearch(searchQuery.toString());
        searchResults = query.isEmpty() ? List.of() : markers.stream()
                .filter(marker -> normalizeSearch(marker.measurement().stationName()).contains(query)
                        || normalizeSearch(marker.measurement().values().getOrDefault("riverName", "")).contains(query))
                .sorted(Comparator.<StationMarker, Boolean>comparing(marker ->
                                !normalizeSearch(marker.measurement().stationName()).startsWith(query))
                        .thenComparing(marker -> marker.measurement().stationName(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(StationMarker::source)
                        .thenComparing(StationMarker::stationKey))
                .limit(MAX_SEARCH_RESULTS)
                .toList();
        searchSelection = Math.min(searchSelection, Math.max(0, searchResults.size() - 1));
    }

    private boolean handleSearchKey(int keycode) {
        switch (keycode) {
            case Input.Keys.ESCAPE -> searchFocused = false;
            case Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER -> selectSearchResult(searchSelection);
            case Input.Keys.UP -> searchSelection = Math.max(0, searchSelection - 1);
            case Input.Keys.DOWN -> searchSelection = Math.min(Math.max(0, searchResults.size() - 1),
                    searchSelection + 1);
            case Input.Keys.BACKSPACE -> {
                if (!searchQuery.isEmpty()) {
                    int end = searchQuery.length();
                    searchQuery.delete(searchQuery.offsetByCodePoints(end, -1), end);
                    searchSelection = 0;
                    updateSearchResults();
                }
            }
            default -> { return false; }
        }
        return true;
    }

    private void selectSearchResult(int index) {
        if (index < 0 || index >= searchResults.size()) return;
        StationMarker marker = searchResults.get(index);
        activeSources.add(marker.source());
        selectedMarker = marker;
        searchFocused = false;
        searchQuery.setLength(0);
        searchSelection = 0;
        updateSearchResults();

        var measurement = marker.measurement();
        camera.position.set(worldX(measurement.longitude()), worldY(measurement.latitude()), 0);
        camera.zoom = Math.min(camera.zoom, 0.35f);
        constrainCamera();
        saveMapSettings();
    }

    private float searchWidth() {
        return Math.max(1f, Math.min(290f, Gdx.graphics.getWidth() - 2f * FILTER_LEFT));
    }

    private float searchLeft() {
        return Gdx.graphics.getWidth() - FILTER_LEFT - searchWidth();
    }

    private float searchTop() {
        if (searchLeft() >= FILTER_LEFT + FILTER_WIDTH + 8f) return FILTER_TOP;
        return FILTER_TOP + FILTER_HEADER_HEIGHT
                + FILTER_ROW_HEIGHT * MeasurementApi.Source.values().length + FILTER_BOTTOM_PADDING + 8f;
    }

    private int searchRows() {
        return searchFocused && !searchQuery.toString().isBlank() ? Math.max(1, searchResults.size()) : 0;
    }

    private boolean inSearchPanel(int x, int y) {
        return x >= searchLeft() && x <= searchLeft() + searchWidth()
                && y >= searchTop() && y < searchTop() + SEARCH_FIELD_HEIGHT + searchRows() * SEARCH_ROW_HEIGHT;
    }

    private boolean inThemeButton(int x, int y) {
        float left = Gdx.graphics.getWidth() - THEME_BUTTON_MARGIN - THEME_BUTTON_WIDTH;
        float top = Gdx.graphics.getHeight() - THEME_BUTTON_MARGIN - THEME_BUTTON_HEIGHT;
        return x >= left && x <= left + THEME_BUTTON_WIDTH
                && y >= top && y <= top + THEME_BUTTON_HEIGHT;
    }

    private boolean inSimulationButton(int x, int y) {
        return inThemeButton(x, y + (int) simulationButtonOffset());
    }

    private float simulationButtonOffset() {
        return THEME_BUTTON_HEIGHT + 8f;
    }

    private void advanceCloudSimulation() {
        stopScenario();
        if (cloudScenarioIndex == CLOUD_PRESETS.size()) {
            cloudScenarioIndex = 0;
            Gdx.app.log("Simulation", "Cloud simulation cleared");
            measurements.remove(MeasurementApi.Source.SIMULATION);
            updateMarkers(MeasurementApi.Source.SIMULATION, List.of());
            return;
        }

        int percentage = CLOUD_PRESETS.get(cloudScenarioIndex++);
        Gdx.app.log("Simulation", "Cloud cover: " + percentage + "%");
        showSimulatedCloudCover(percentage, true);
    }

    private void showSimulatedCloudCover(int percentage, boolean focus) {
        var source = MeasurementApi.Source.SIMULATION;
        var measurement = new MeasurementApi.Measurement("local-cloud-demo", "Simulacija · Ljubljana",
                46.0569, 14.5058, Instant.now(),
                Map.of("cloudCover", percentage + " %", "cloudClass", CloudCoverScenario.cloudClass(percentage)));
        List<MeasurementApi.Measurement> loaded = List.of(measurement);
        if (focus) activeSources.add(source);
        measurements.put(source, loaded);
        updateMarkers(source, loaded);
        if (!focus) return;
        selectedMarker = markers.get(markers.size() - 1);
        camera.position.set(worldX(measurement.longitude()), worldY(measurement.latitude()), 0);
        camera.zoom = Math.min(camera.zoom, 0.35f);
        constrainCamera();
    }

    private float scenarioButtonOffset() {
        return 2 * simulationButtonOffset();
    }

    private float scenarioPanelBottom() {
        return THEME_BUTTON_MARGIN + scenarioButtonOffset() + THEME_BUTTON_HEIGHT + 8f;
    }

    private int scenarioRowAt(int x, int y) {
        if (inThemeButton(x, y + (int) scenarioButtonOffset())) return 0;
        float right = Gdx.graphics.getWidth() - THEME_BUTTON_MARGIN;
        if (!scenarioPanelOpen || x < right - SCENARIO_WIDTH || x > right) return -1;
        float fromTop = Gdx.graphics.getHeight() - scenarioPanelBottom() - 5 * SCENARIO_ROW_HEIGHT;
        float offset = y - fromTop;
        return offset >= 0 && offset < 5 * SCENARIO_ROW_HEIGHT
                ? 1 + (int) (offset / SCENARIO_ROW_HEIGHT) : -1;
    }

    private void chooseScenarioRow(int row) {
        if (row == 0) {
            scenarioPanelOpen = !scenarioPanelOpen;
        } else if (row == 4) {
            if (runningScenario == null) startScenario();
            else stopScenario();
        } else if (runningScenario == null) {
            switch (row) {
                case 1 -> initialPreset = (initialPreset + 1) % CLOUD_PRESETS.size();
                case 2 -> targetPreset = (targetPreset + 1) % CLOUD_PRESETS.size();
                case 3 -> durationPreset = (durationPreset + 1) % SCENARIO_DURATIONS.size();
                default -> { }
            }
        }
    }

    private void startScenario() {
        cloudScenarioIndex = 0;
        runningScenario = new CloudCoverScenario(CLOUD_PRESETS.get(initialPreset),
                CLOUD_PRESETS.get(targetPreset), SCENARIO_DURATIONS.get(durationPreset), System.nanoTime());
        scenarioValue = runningScenario.initial();
        scenarioStatus = "Poteka";
        showSimulatedCloudCover(scenarioValue, true);
        Gdx.app.log("Simulation", "Measurement scenario started");
    }

    private void stopScenario() {
        if (runningScenario == null) return;
        runningScenario = null;
        scenarioStatus = "Ustavljeno: " + scenarioValue + " %";
        Gdx.app.log("Simulation", "Measurement scenario stopped");
    }

    private void updateScenario(long now) {
        if (runningScenario == null) return;
        int value = runningScenario.percentageAt(now);
        if (value != scenarioValue) {
            scenarioValue = value;
            showSimulatedCloudCover(value, false);
        }
        if (runningScenario.finishedAt(now)) {
            runningScenario = null;
            scenarioStatus = "Rezultat: " + value + " % · " + CloudCoverScenario.cloudClass(value);
            Gdx.app.log("Simulation", "Measurement scenario finished at " + value + "%");
        }
    }

    private void drawScenarioPanel() {
        if (!scenarioPanelOpen) return;
        float x = Gdx.graphics.getWidth() - THEME_BUTTON_MARGIN - SCENARIO_WIDTH;
        float y = scenarioPanelBottom();
        float height = 5 * SCENARIO_ROW_HEIGHT;
        shapes.setProjectionMatrix(screenProjection);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(darkMode ? DARK_PANEL : Color.WHITE);
        roundedRect(x, y, SCENARIO_WIDTH, height, 7f);
        shapes.setColor(darkMode ? DARK_HIGHLIGHT : LIGHT_HIGHLIGHT);
        shapes.rect(x, y + SCENARIO_ROW_HEIGHT, SCENARIO_WIDTH, SCENARIO_ROW_HEIGHT);
        shapes.end();

        String[] rows = {
                "Začetek: " + CLOUD_PRESETS.get(initialPreset) + " %",
                "Cilj: " + CLOUD_PRESETS.get(targetPreset) + " %",
                "Trajanje: " + SCENARIO_DURATIONS.get(durationPreset) + " s",
                runningScenario == null ? "Zaženi scenarij" : "Ustavi scenarij",
                scenarioStatus,
        };
        batch.setProjectionMatrix(screenProjection);
        batch.begin();
        for (int i = 0; i < rows.length; i++) {
            font.setColor(runningScenario != null && i < 3 ? mutedTextColor() : textColor());
            drawPopupLine(rows[i], x + 12f, y + height - 8f - i * SCENARIO_ROW_HEIGHT, SCENARIO_WIDTH - 24f);
        }
        batch.end();
    }

    private void toggleTheme() {
        darkMode = !darkMode;
        Gdx.app.log("Map", darkMode ? "Dark theme enabled" : "Light theme enabled");
        preferences.putBoolean("theme.dark", darkMode);
        preferences.flush();
    }

    private Color textColor() {
        return darkMode ? DARK_TEXT : Color.DARK_GRAY;
    }

    private Color mutedTextColor() {
        return darkMode ? DARK_MUTED : Color.GRAY;
    }

    private void drawMapButton(String label, float offset) {
        float x = Gdx.graphics.getWidth() - THEME_BUTTON_MARGIN - THEME_BUTTON_WIDTH;
        float y = THEME_BUTTON_MARGIN + offset;
        shapes.setProjectionMatrix(screenProjection);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(darkMode ? DARK_BORDER : Color.LIGHT_GRAY);
        roundedRect(x + 2f, y - 2f, THEME_BUTTON_WIDTH, THEME_BUTTON_HEIGHT, 7f);
        shapes.setColor(darkMode ? DARK_PANEL : Color.WHITE);
        roundedRect(x, y, THEME_BUTTON_WIDTH, THEME_BUTTON_HEIGHT, 7f);
        shapes.end();
        batch.setProjectionMatrix(screenProjection);
        batch.begin();
        font.setColor(textColor());
        drawPopupLine(label, x + 13f,
                y + THEME_BUTTON_HEIGHT - 11f, THEME_BUTTON_WIDTH - 26f);
        batch.end();
    }

    private void drawSearch() {
        float x = searchLeft();
        float top = Gdx.graphics.getHeight() - searchTop();
        float width = searchWidth();
        int rows = searchRows();
        float height = SEARCH_FIELD_HEIGHT + rows * SEARCH_ROW_HEIGHT;

        shapes.setProjectionMatrix(screenProjection);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(darkMode ? DARK_BORDER : Color.LIGHT_GRAY);
        shapes.rect(x + 2f, top - height - 2f, width, height);
        shapes.setColor(darkMode ? DARK_PANEL : Color.WHITE);
        shapes.rect(x, top - height, width, height);
        if (searchFocused) {
            shapes.setColor(0.19f, 0.49f, 0.36f, 1f);
            shapes.rect(x, top - SEARCH_FIELD_HEIGHT, width, 2f);
        }
        if (rows > 0 && !searchResults.isEmpty()) {
            shapes.setColor(darkMode ? DARK_HIGHLIGHT : LIGHT_HIGHLIGHT);
            shapes.rect(x, top - SEARCH_FIELD_HEIGHT - (searchSelection + 1) * SEARCH_ROW_HEIGHT,
                    width, SEARCH_ROW_HEIGHT);
        }
        shapes.end();

        batch.setProjectionMatrix(screenProjection);
        batch.begin();
        font.setColor(searchQuery.isEmpty() ? mutedTextColor() : textColor());
        String label = searchQuery.isEmpty() ? "Poišči merilno postajo" : searchQuery.toString();
        drawPopupLine(label, x + 12f, top - 10f, width - 24f);
        font.setColor(textColor());
        if (rows > 0 && searchResults.isEmpty()) {
            drawPopupLine("Ni zadetkov", x + 12f, top - SEARCH_FIELD_HEIGHT - 8f, width - 24f);
        } else {
            for (int i = 0; i < rows; i++) {
                StationMarker marker = searchResults.get(i);
                String result = marker.measurement().stationName() + " (" + marker.source().label + ")";
                drawPopupLine(result, x + 12f, top - SEARCH_FIELD_HEIGHT - i * SEARCH_ROW_HEIGHT - 8f,
                        width - 24f);
            }
        }
        batch.end();
    }

    private void selectMarker(int screenX, int screenY) {
        List<StationMarker> hits = new ArrayList<>();
        long now = System.nanoTime();
        for (StationMarker marker : markers) {
            if (!activeSources.contains(marker.source())) continue;
            projectMarker(marker);
            float dx = markerPosition.x - screenX;
            float dy = markerPosition.y - (Gdx.graphics.getHeight() - screenY);
            float hitRadius = markerRadius(marker, now) + 4f;
            if (dx * dx + dy * dy <= hitRadius * hitRadius) hits.add(marker);
        }
        if (hits.isEmpty()) {
            selectedMarker = null;
        } else {
            int previous = hits.indexOf(selectedMarker);
            selectedMarker = hits.get((previous + 1) % hits.size());
        }
    }

    private void projectMarker(StationMarker marker) {
        MeasurementApi.Measurement measurement = marker.measurement();
        markerPosition.set(worldX(measurement.longitude()), worldY(measurement.latitude()), 0);
        camera.project(markerPosition);
    }

    private Color markerColor(MeasurementApi.Source source) {
        return switch (source) {
            case WEATHER -> darkMode ? DARK_WEATHER : Color.ORANGE;
            case WATER -> darkMode ? DARK_WATER : Color.BLUE;
            case AIR -> darkMode ? DARK_AIR : Color.FOREST;
            case MOBILE -> darkMode ? DARK_MOBILE : Color.TEAL;
            case SIMULATION -> darkMode ? Color.SKY : Color.NAVY;
        };
    }

    private static float markerRadius(StationMarker marker, long now) {
        long remaining = marker.pulseEnd() - now;
        if (remaining <= 0) return MARKER_RADIUS;
        float progress = 1f - (float) remaining / PULSE_DURATION;
        return MARKER_RADIUS * (1f + 0.8f * MathUtils.sin(MathUtils.PI * progress));
    }

    private void drawMarkers(long now) {
        screenProjection.setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        shapes.setProjectionMatrix(screenProjection);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        for (StationMarker marker : markers) {
            if (!activeSources.contains(marker.source())) continue;
            projectMarker(marker);
            float radius = markerRadius(marker, now);
            float outerRadius = radius + 2f;
            if (markerPosition.x < -outerRadius || markerPosition.x > Gdx.graphics.getWidth() + outerRadius
                    || markerPosition.y < -outerRadius || markerPosition.y > Gdx.graphics.getHeight() + outerRadius) continue;
            shapes.setColor(marker.equals(selectedMarker) ? Color.GOLD : Color.WHITE);
            shapes.circle(markerPosition.x, markerPosition.y, outerRadius, 16);
            shapes.setColor(markerColor(marker.source()));
            shapes.circle(markerPosition.x, markerPosition.y, radius, 16);
        }
        shapes.end();
    }

    private void drawSimulationLabel() {
        var source = MeasurementApi.Source.SIMULATION;
        if (!activeSources.contains(source)) return;
        List<MeasurementApi.Measurement> loaded = measurements.get(source);
        if (loaded == null || loaded.isEmpty()) return;
        MeasurementApi.Measurement measurement = loaded.get(0);
        markerPosition.set(worldX(measurement.longitude()), worldY(measurement.latitude()), 0);
        camera.project(markerPosition);
        float width = 196f;
        float height = 28f;
        float x = markerPosition.x + 17f;
        float y = markerPosition.y - height / 2f;
        if (x + width > Gdx.graphics.getWidth()) x = markerPosition.x - width - 17f;
        if (x < 0 || y < 0 || y + height > Gdx.graphics.getHeight()
                || markerPosition.x < 0 || markerPosition.x > Gdx.graphics.getWidth()) return;

        shapes.setProjectionMatrix(screenProjection);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(darkMode ? DARK_PANEL : Color.WHITE);
        roundedRect(x, y, width, height, 5f);
        shapes.end();

        batch.setProjectionMatrix(screenProjection);
        batch.begin();
        font.setColor(textColor());
        var values = measurement.values();
        drawPopupLine(values.get("cloudClass") + " · " + values.get("cloudCover"),
                x + 10f, y + height - 7f, width - 20f);
        batch.end();
    }

    private void drawSelection() {
        if (selectedMarker == null) return;
        MeasurementApi.Measurement measurement = selectedMarker.measurement();
        float width = Math.min(360f, Gdx.graphics.getWidth() - 16f);
        int rows = Math.max(1, measurement.values().size());
        float height = 110f + rows * 23f;
        float x = 8f;
        float y = Math.max(24f, Gdx.graphics.getHeight() - height - FILTER_TOP - FILTER_HEADER_HEIGHT
                - FILTER_ROW_HEIGHT * MeasurementApi.Source.values().length - FILTER_BOTTOM_PADDING - 12f);

        shapes.setProjectionMatrix(screenProjection);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(darkMode ? DARK_BORDER : Color.LIGHT_GRAY);
        shapes.rect(x + 3f, y - 3f, width, height);
        shapes.setColor(darkMode ? DARK_PANEL : Color.WHITE);
        shapes.rect(x, y, width, height);
        shapes.setColor(markerColor(selectedMarker.source()));
        shapes.rect(x, y + height - 5f, width, 5f);
        shapes.setColor(darkMode ? DARK_BORDER : Color.LIGHT_GRAY);
        shapes.rect(x + 14f, y + height - 92f, width - 28f, 1f);
        shapes.end();

        batch.setProjectionMatrix(screenProjection);
        batch.begin();
        font.setColor(markerColor(selectedMarker.source()));
        drawPopupLine(selectedMarker.source().label.toUpperCase(), x + 14f, y + height - 15f, width - 28f);
        font.setColor(textColor());
        drawPopupLine(measurement.stationName(), x + 14f, y + height - 37f, width - 28f);
        font.setColor(mutedTextColor());
        drawPopupLine("Zadnja meritev: " + DISPLAY_TIME.format(measurement.measuredAt()),
                x + 14f, y + height - 65f, width - 28f);
        float lineY = y + height - 105f;
        if (measurement.values().isEmpty()) {
            font.draw(batch, "Ni podatkov o meritvi", x + 14f, lineY);
        } else {
            for (String field : selectedMarker.source().fields) {
                String value = measurement.values().get(field);
                if (value == null) continue;
                font.setColor(mutedTextColor());
                drawPopupLine(fieldLabel(field), x + 14f, lineY, width * 0.52f);
                font.setColor(textColor());
                drawPopupLine(value, x + width * 0.58f, lineY, width * 0.37f);
                lineY -= 23f;
            }
        }
        batch.end();
        font.setColor(textColor());
    }

    private static String fieldLabel(String field) {
        return switch (field) {
            case "cloudCover" -> "Oblačnost";
            case "cloudClass" -> "Razred";
            case "topic" -> "Tema";
            case "value" -> "Vrednost";
            case "temperature" -> "Temperatura";
            case "humidity" -> "Vla?nost";
            case "windSpeed" -> "Hitrost vetra";
            case "windDirection" -> "Smer vetra";
            case "precipitation" -> "Padavine";
            case "riverName" -> "Reka";
            case "waterLevel" -> "Vodostaj";
            case "waterFlow" -> "Pretok";
            case "pm10" -> "PM10";
            case "pm2_5" -> "PM2.5";
            case "o3" -> "O3";
            case "co" -> "CO";
            case "so2" -> "SO2";
            case "airQualityIndex" -> "Indeks kakovosti zraka";
            default -> field;
        };
    }

    private void drawPopupLine(String text, float x, float y, float width) {
        font.draw(batch, text, x, y, 0, text.length(), width, Align.left, false, "...");
    }

    private MeasurementApi.Source filterAt(int screenX, int screenY) {
        if (screenX < FILTER_LEFT || screenX > FILTER_LEFT + FILTER_WIDTH) return null;
        float offset = screenY - FILTER_TOP - FILTER_HEADER_HEIGHT;
        int index = (int) (offset / FILTER_ROW_HEIGHT);
        MeasurementApi.Source[] sources = MeasurementApi.Source.values();
        return offset >= 0 && index < sources.length ? sources[index] : null;
    }

    private void toggleFilter(MeasurementApi.Source source) {
        if (activeSources.contains(source)) {
            activeSources.remove(source);
            if (selectedMarker != null && selectedMarker.source() == source) selectedMarker = null;
        } else {
            activeSources.add(source);
        }
        saveMapSettings();
    }

    private void saveMapSettings() {
        if (!initialized) return;
        preferences.putFloat("map.x", camera.position.x);
        preferences.putFloat("map.y", camera.position.y);
        preferences.putFloat("map.zoom", camera.zoom);
        for (MeasurementApi.Source source : MeasurementApi.Source.values()) {
            preferences.putBoolean("filter." + source.name(), activeSources.contains(source));
        }
        preferences.flush();
    }

    private void drawFilters() {
        MeasurementApi.Source[] sources = MeasurementApi.Source.values();
        float panelHeight = FILTER_HEADER_HEIGHT + FILTER_ROW_HEIGHT * sources.length + FILTER_BOTTOM_PADDING;
        float top = Gdx.graphics.getHeight() - FILTER_TOP;
        float bottom = top - panelHeight;

        shapes.setProjectionMatrix(screenProjection);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(darkMode ? DARK_BORDER : Color.LIGHT_GRAY);
        roundedRect(FILTER_LEFT + 2f, bottom - 3f, FILTER_WIDTH, panelHeight, 8f);
        shapes.setColor(darkMode ? DARK_PANEL : Color.WHITE);
        roundedRect(FILTER_LEFT, bottom, FILTER_WIDTH, panelHeight, 8f);
        shapes.setColor(darkMode ? DARK_BORDER : Color.LIGHT_GRAY);
        shapes.rect(FILTER_LEFT + 14f, top - FILTER_HEADER_HEIGHT + 2f, FILTER_WIDTH - 28f, 1f);
        for (int i = 0; i < sources.length; i++) {
            MeasurementApi.Source source = sources[i];
            float centerY = top - FILTER_HEADER_HEIGHT - (i + 0.5f) * FILTER_ROW_HEIGHT;
            shapes.setColor(markerColor(source));
            shapes.circle(FILTER_LEFT + 21f, centerY, 5f, 20);
            boolean enabled = activeSources.contains(source);
            shapes.setColor(enabled ? new Color(0.19f, 0.49f, 0.36f, 1f) : new Color(0.78f, 0.81f, 0.79f, 1f));
            roundedRect(FILTER_LEFT + FILTER_WIDTH - 49f, centerY - 9f, 32f, 18f, 9f);
            shapes.setColor(Color.WHITE);
            shapes.circle(FILTER_LEFT + FILTER_WIDTH - (enabled ? 26f : 40f), centerY, 6f, 20);
        }
        shapes.end();

        batch.setProjectionMatrix(screenProjection);
        batch.begin();
        font.setColor(textColor());
        drawPopupLine("Prikaz meritev", FILTER_LEFT + 15f, top - 11f, FILTER_WIDTH - 30f);
        smallFont.setColor(mutedTextColor());
        smallFont.draw(batch, "Vklop slojev in \u0161tevilo meritev", FILTER_LEFT + 15f, top - 32f);
        for (int i = 0; i < sources.length; i++) {
            MeasurementApi.Source source = sources[i];
            float centerY = top - FILTER_HEADER_HEIGHT - (i + 0.5f) * FILTER_ROW_HEIGHT;
            font.setColor(activeSources.contains(source) ? textColor() : mutedTextColor());
            drawPopupLine(source.label, FILTER_LEFT + 35f, centerY + 7f, 95f);
            smallFont.setColor(mutedTextColor());
            smallFont.draw(batch, measurementStatus(source), FILTER_LEFT + 115f, centerY + 6f);
        }
        batch.end();
        font.setColor(textColor());
    }

    private void roundedRect(float x, float y, float width, float height, float radius) {
        shapes.rect(x + radius, y, width - 2 * radius, height);
        shapes.rect(x, y + radius, radius, height - 2 * radius);
        shapes.rect(x + width - radius, y + radius, radius, height - 2 * radius);
        shapes.circle(x + radius, y + radius, radius, 20);
        shapes.circle(x + width - radius, y + radius, radius, 20);
        shapes.circle(x + radius, y + height - radius, radius, 20);
        shapes.circle(x + width - radius, y + height - radius, radius, 20);
    }

    private String measurementStatus(MeasurementApi.Source source) {
        if (source == MeasurementApi.Source.SIMULATION && !measurements.containsKey(source)) return "0";
        if (failedMeasurements.contains(source)) return "napaka";
        List<MeasurementApi.Measurement> loaded = measurements.get(source);
        return loaded == null ? "..." : Integer.toString(loaded.size());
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
            float defaultZoom = Math.min(maxCameraZoom, Math.max((worldX(16.8) - worldX(13.2)) / width,
                    (worldY(46.95) - worldY(45.35)) / height));
            float savedZoom = preferences.getFloat("map.zoom", defaultZoom);
            camera.zoom = Float.isFinite(savedZoom) && savedZoom > 0f
                    ? MathUtils.clamp(savedZoom, MIN_CAMERA_ZOOM, maxCameraZoom) : defaultZoom;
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
        long now = System.nanoTime();
        refreshMeasurements(now);
        updateScenario(now);
        if (darkMode) ScreenUtils.clear(0.08f, 0.12f, 0.11f, 1f);
        else ScreenUtils.clear(0.93f, 0.95f, 0.94f, 1f);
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
        if (darkMode) drawDarkMapOverlay();
        dslLayer.drawGeometry(shapes, camera, darkMode);
        drawMarkers(now);
        dslLayer.drawLabels(batch, smallFont, camera, screenProjection, darkMode);
        drawSimulationLabel();
        drawSelection();
        drawFilters();
        drawSearch();
        drawMapButton(darkMode ? "Svetli način" : "Temni način", 0);
        String simulationLabel = cloudScenarioIndex == 0 ? "Simuliraj oblake"
                : cloudScenarioIndex == CLOUD_PRESETS.size() ? "Končaj simulacijo" : "Naslednji primer";
        drawMapButton(simulationLabel, simulationButtonOffset());
        drawMapButton(scenarioPanelOpen ? "Zapri nastavitve" : "Scenarij meritev", scenarioButtonOffset());
        drawScenarioPanel();
        batch.getProjectionMatrix().setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        batch.begin();
        font.setColor(textColor());
        font.draw(batch, "(C) OpenStreetMap contributors", 8f, 18f);
        batch.end();
    }

    private void drawDarkMapOverlay() {
        screenProjection.setToOrtho2D(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        shapes.setProjectionMatrix(screenProjection);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(0.02f, 0.05f, 0.04f, 0.48f);
        shapes.rect(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        shapes.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    private void requestTile(TileKey key) {
        if (requested.contains(key) || System.currentTimeMillis() < failedUntil.getOrDefault(key, 0L)) return;
        requested.add(key);
        downloader.execute(() -> {
            byte[] data = tileCache.load(key.zoom, key.x, key.y);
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
                    tileCache.invalidate(key.zoom, key.x, key.y);
                    Gdx.app.error("MapScreen", "Could not decode map tile " + key, exception);
                    failedUntil.put(key, System.currentTimeMillis() + 10000);
                }
            });
        });
    }

    static float worldX(double longitude) {
        return (float) ((longitude + 180d) / 360d * WORLD_SIZE);
    }

    static float worldY(double latitude) {
        double radians = Math.toRadians(latitude);
        double y = (1d - Math.log(Math.tan(radians) + 1d / Math.cos(radians)) / Math.PI) / 2d;
        return (float) ((1d - y) * WORLD_SIZE);
    }

    @Override
    public void dispose() {
        saveMapSettings();
        disposed = true;
        downloader.shutdownNow();
        measurementLoader.shutdownNow();
        for (Texture tile : tiles.values()) tile.dispose();
        tiles.clear();
        font.dispose();
        smallFont.dispose();
        shapes.dispose();
        batch.dispose();
    }

    private record StationMarker(MeasurementApi.Source source, String stationKey,
                                 MeasurementApi.Measurement measurement, long pulseEnd) { }

    private record TileKey(int zoom, int x, int y) { }
}
