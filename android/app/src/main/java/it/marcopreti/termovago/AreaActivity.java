// "Offline maps": the user frames an area and downloads it, to have the basemap even where the phone has no signal. The areas
// already downloaded are outlined in green. What is on screen is what gets downloaded: the more the map is zoomed in, the less it
// weighs. Leaving halfway cancels, and the previous areas stay. The real work is in OfflineMap.
package it.marcopreti.termovago;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.LocationManager;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class AreaActivity extends Activity {

    private static final int GREEN = 0xFF1E9E5A;
    private static final LatLng ITALY = new LatLng(42.5, 12.5);

    private MapView view;
    private MapLibreMap map;
    private TextView text;
    private Button download;
    private Button delete;
    private boolean inProgress = false;
    private volatile boolean cancelled = false;
    private boolean confirmDelete = false;

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        MapLibre.getInstance(this);
        build(savedState);
        view.getMapAsync(m -> {
            map = m;
            // Fixed with north at the top: what is on screen is a rectangle, the same one that gets downloaded.
            map.getUiSettings().setRotateGesturesEnabled(false);
            map.getUiSettings().setTiltGesturesEnabled(false);
            if (savedState == null) {
                goToStart();
            }
            map.addOnCameraIdleListener(this::describe);
            showAreas();
        });
    }

    // It starts from Italy and moves to where the user is as soon as Android says so. A new position is requested: the last known
    // one can be hours old. If the map has been moved in the meantime, it is left where it is.
    private void goToStart() {
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(ITALY, 5));
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        boolean[] moved = {false};
        map.addOnCameraMoveStartedListener(reason ->
                moved[0] |= reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE);
        getSystemService(LocationManager.class).getCurrentLocation(LocationManager.FUSED_PROVIDER, null, getMainExecutor(),
                here -> {
                    if (here != null && !moved[0] && !inProgress && !isDestroyed()) {
                        map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(here.getLatitude(), here.getLongitude()), 11));
                    }
                });
    }

    // The basemap, rebuilt because the file may have changed, and the outlines of the areas.
    private void showAreas() {
        Basemap.prepare(this, map, basemap -> {
            List<Feature> outlines = new ArrayList<>();
            for (Tiles.Area z : OfflineMap.areas(this)) {
                outlines.add(Feature.fromGeometry(LineString.fromLngLats(List.of(Point.fromLngLat(z.west, z.south),
                        Point.fromLngLat(z.east, z.south), Point.fromLngLat(z.east, z.north), Point.fromLngLat(z.west, z.north),
                        Point.fromLngLat(z.west, z.south)))));
            }
            basemap.style.addSource(new GeoJsonSource("areas", FeatureCollection.fromFeatures(outlines)));
            basemap.style.addLayer(new LineLayer("areas_background", "areas").withProperties(
                    PropertyFactory.lineColor(Color.WHITE), PropertyFactory.lineWidth(7f)));
            basemap.style.addLayer(new LineLayer("areas", "areas").withProperties(
                    PropertyFactory.lineColor(GREEN), PropertyFactory.lineWidth(4f)));
        });
        File f = OfflineMap.file(this);
        confirmDelete = false;
        // Hidden but keeping its place: if it disappeared the map would change height, and the framed area with it.
        delete.setVisibility(f == null ? View.INVISIBLE : View.VISIBLE);
        delete.setText(f == null ? null : getString(R.string.delete_maps, Math.max(1, f.length() / 1e6)));
    }

    private Tiles.Area framed() {
        LatLngBounds b = map.getProjection().getVisibleRegion().latLngBounds;
        return new Tiles.Area(b.getLatSouth(), b.getLonWest(), b.getLatNorth(), b.getLonEast());
    }

    // How large the framed area is, and whether it can be downloaded.
    private void describe() {
        if (inProgress || isDestroyed()) {
            return;
        }
        Tiles.Area z = framed();
        boolean tooMuch = Tiles.count(z) > OfflineMap.MAX_TILES;
        boolean network = Basemap.online(this);
        text.setText(!network ? getString(R.string.area_offline) : tooMuch ? getString(R.string.area_too_large)
                : getString(R.string.area_shown, z.widthKm(), z.heightKm()));
        enable(network && !tooMuch);
    }

    private void enable(boolean yes) {
        download.setEnabled(yes);
        download.setAlpha(yes ? 1f : 0.4f);
    }

    private void onDownload() {
        if (inProgress) {
            cancelled = true;
            enable(false);   // it stops as soon as the tile on its way arrives
            return;
        }
        Tiles.Area z = framed();
        long all = Tiles.count(z);
        inProgress = true;
        cancelled = false;
        download.setText(R.string.cancel);
        delete.setVisibility(View.INVISIBLE);
        text.setText(getString(R.string.area_downloading, 0));
        // With the screen off Android could suspend the app halfway.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(() -> {
            int result;
            try {
                OfflineMap.download(getApplicationContext(), z, done -> runOnUiThread(() -> {
                    if (inProgress) {
                        text.setText(getString(R.string.area_downloading, done * 100 / all));
                    }
                }), () -> cancelled);
                result = R.string.area_done;
            } catch (OfflineMap.TooLarge e) {
                result = R.string.area_too_heavy;
            } catch (IOException e) {
                Log.w("Termovago", "area not downloaded", e);
                result = cancelled ? 0 : R.string.area_error;
            }
            int message = result;
            runOnUiThread(() -> finished(message));
        }).start();
    }

    // message is 0 if the download was cancelled: there is nothing to say.
    private void finished(int message) {
        if (isDestroyed()) {
            return;
        }
        inProgress = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        download.setText(R.string.download_area);
        showAreas();
        describe();
        if (message != 0) {
            text.setText(message);
        }
    }

    // The first tap asks for confirmation, the second deletes: doing it by mistake just before setting out on a trip would be a
    // real nuisance.
    private void onDelete() {
        if (!confirmDelete) {
            confirmDelete = true;
            delete.setText(R.string.delete_maps_confirm);
            return;
        }
        OfflineMap.delete(this);
        showAreas();
        describe();
    }

    private void build(Bundle savedState) {
        LinearLayout root = Ui.column(this);
        root.setFitsSystemWindows(true);
        int m = Ui.dp(this, 16);
        TextView title = Ui.text(this, 20, R.color.text, true);
        title.setText(R.string.offline_maps);
        LinearLayout header = Ui.header(this, title);
        header.setPadding(m, m / 2, m, m / 2);
        root.addView(header);
        view = new MapView(this);
        view.onCreate(savedState);
        root.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout below = Ui.column(this);
        below.setPadding(m, m / 2, m, m);
        text = Ui.text(this, 15, R.color.text, false);
        text.setMinLines(2);   // constant height: otherwise the map, and so the area, would change with the text
        below.addView(text);
        download = Ui.button(this, true);
        download.setText(R.string.download_area);
        download.setOnClickListener(v -> onDownload());
        below.addView(download, Ui.withMargin(this));
        delete = Ui.button(this, false);
        delete.setVisibility(View.INVISIBLE);
        delete.setOnClickListener(v -> onDelete());
        below.addView(delete, Ui.withMargin(this));
        root.addView(below);
        setContentView(root);
        enable(false);
    }

    // ---- MapView asks to receive every step of the activity's life cycle ----

    @Override
    protected void onStart() {
        super.onStart();
        view.onStart();
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.onResume();
    }

    @Override
    protected void onPause() {
        view.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        view.onStop();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle output) {
        super.onSaveInstanceState(output);
        view.onSaveInstanceState(output);
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        view.onLowMemory();
    }

    @Override
    protected void onDestroy() {
        cancelled = true;
        view.onDestroy();
        super.onDestroy();
    }
}
