package si.envirowatchsi.rri;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;

import geojson.DslMapExport;
import geojson.GeoJsonPoint;
import geojson.GeoJsonPolygon;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class DslMapLayer {
    private static final Color OVERLAY_COLOR = new Color(0.39f, 0.19f, 0.63f, 1f);
    private static final Color DARK_OVERLAY_COLOR = Color.valueOf("d3a8ffff");

    private record Label(String name, Vector2 position) { }

    private final List<Label> stations = new ArrayList<>();
    private final List<List<Vector2>> rings = new ArrayList<>();
    private final Vector3 screenPoint = new Vector3();
    private String status = "";

    static DslMapLayer load(String filename) {
        DslMapLayer layer = new DslMapLayer();
        if (filename == null || filename.isBlank()) return layer;

        try {
            var features = DslMapExport.convert(Files.readString(Path.of(filename))).getFeatures();
            int areas = 0;
            for (var feature : features) {
                if (feature.getGeometry() instanceof GeoJsonPoint point) {
                    layer.stations.add(new Label(feature.getProperties().getOrDefault("name", ""),
                            project(point.getCoordinates())));
                } else if (feature.getGeometry() instanceof GeoJsonPolygon polygon) {
                    for (var ring : polygon.getCoordinates()) {
                        layer.rings.add(ring.stream().map(DslMapLayer::project).toList());
                    }
                    areas++;
                }
            }
            layer.status = "DSL | Postaje: " + layer.stations.size() + " | Območja: " + areas;
            Gdx.app.log("DSL", layer.status);
        } catch (IOException | RuntimeException exception) {
            layer.stations.clear();
            layer.rings.clear();
            layer.status = "Napaka pri nalaganju DSL. Podrobnosti so v dnevniku.";
            Gdx.app.error("DSL", "Datoteke ni mogoče prikazati: " + filename, exception);
        }
        return layer;
    }

    private static Vector2 project(List<Double> coordinates) {
        double latitude = Math.max(-85.05112878, Math.min(85.05112878, coordinates.get(1)));
        return new Vector2(MapScreen.worldX(coordinates.get(0)), MapScreen.worldY(latitude));
    }

    void drawGeometry(ShapeRenderer shapes, OrthographicCamera camera, boolean darkMode) {
        if (stations.isEmpty() && rings.isEmpty()) return;
        shapes.setProjectionMatrix(camera.combined);
        shapes.begin(ShapeRenderer.ShapeType.Filled);
        shapes.setColor(darkMode ? DARK_OVERLAY_COLOR : OVERLAY_COLOR);
        for (List<Vector2> ring : rings) {
            for (int i = 1; i < ring.size(); i++) {
                Vector2 start = ring.get(i - 1);
                Vector2 end = ring.get(i);
                if (!start.equals(end)) shapes.rectLine(start, end, 2f * camera.zoom);
            }
        }
        for (Label station : stations) {
            Vector2 point = station.position();
            float radius = 11f * camera.zoom;
            shapes.rect(point.x - radius, point.y - radius, radius * 2f, radius * 2f);
        }
        shapes.end();
    }

    void drawLabels(SpriteBatch batch, BitmapFont font, OrthographicCamera camera, Matrix4 projection,
                    boolean darkMode) {
        if (status.isEmpty()) return;
        batch.setProjectionMatrix(projection);
        batch.begin();
        font.setColor(darkMode ? DARK_OVERLAY_COLOR : OVERLAY_COLOR);
        for (Label station : stations) {
            Vector2 point = station.position();
            camera.project(screenPoint.set(point.x, point.y, 0f));
            if (screenPoint.x >= 0 && screenPoint.x < Gdx.graphics.getWidth()
                    && screenPoint.y >= 0 && screenPoint.y < Gdx.graphics.getHeight()) {
                font.draw(batch, station.name(), screenPoint.x + 14f, screenPoint.y + 7f);
            }
        }
        font.draw(batch, status, 8f, 37f);
        batch.end();
    }
}
