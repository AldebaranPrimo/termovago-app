// The square map on the main screen: always centred on the current position, with the route of the last few minutes. How much
// ground it shows depends on the speed (MapWidth). It cannot be moved with the fingers: a tap opens the full-screen one, which
// also carries the map credits.
package it.marcopreti.termovago;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;

import java.io.File;
import java.util.List;
import java.util.Objects;

final class SmallMap {

    static final int SIDE_DP = 150;

    // About ten minutes of route: enough to leave the tile at any pace, without redrawing a recording of several hours each time.
    private static final int POINTS_SHOWN = 300;
    private static final double EARTH_CIRCUMFERENCE_M = 40_075_016.686;
    private static final int WORLD_SIDE_DP = 512;   // this wide at zoom 0, and double at each further zoom level

    final MapView view;
    private final Activity activity;
    private File downloaded;              // the offline map file in use, null if there is none
    private MapLibreMap map;
    private Route route;
    private boolean centred = false;

    // Creates the map and puts it in the given tile. The screen must be visible: the lifecycle steps after those already past are
    // forwarded by the screen itself, calling the methods of view.
    SmallMap(Activity a, FrameLayout tile, Runnable onTap) {
        MapLibre.getInstance(a);
        activity = a;
        // textureMode: only this way does the map respect the rounded corners and scroll with the rest of the screen.
        view = new MapView(a, MapLibreMapOptions.createFromAttributes(a).textureMode(true));
        view.onCreate(null);
        view.onStart();
        view.onResume();
        tile.addView(view);
        view.getMapAsync(m -> {
            m.getUiSettings().setAllGesturesEnabled(false);
            m.getUiSettings().setLogoEnabled(false);
            m.getUiSettings().setAttributionEnabled(false);
            m.addOnMapClickListener(where -> {
                onTap.run();
                return true;
            });
            map = m;
            loadBasemap();
        });
        tile.setContentDescription(a.getString(R.string.small_map));
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    // On returning to the screen: if an area has been downloaded or deleted in the meantime, the basemap is rebuilt.
    void resume() {
        view.onResume();
        if (map != null && !Objects.equals(downloaded, OfflineMap.file(activity))) {
            route = null;
            loadBasemap();
        }
    }

    private void loadBasemap() {
        downloaded = OfflineMap.file(activity);
        Route.prepare(activity, map, p -> route = p);
    }

    // Follows the position and adds the new readings. To be called every second, only if the position is known.
    void update(State s) {
        if (route == null) {
            return;   // the basemap is still loading
        }
        List<Track.TrackPoint> points = s.track.points;
        if (!points.isEmpty()) {
            route.show(s.track, Math.max(0, points.size() - POINTS_SHOWN));
        }
        route.markPosition(s.lat, s.lon);
        var moved = CameraUpdateFactory.newLatLngZoom(new LatLng(s.lat, s.lon), zoom(s.width.metres(), s.lat));
        if (centred) {
            map.easeCamera(moved, 900);
        } else {
            map.moveCamera(moved);
            centred = true;
        }
    }

    // The zoom at which the side of the tile covers the given metres. It depends on the latitude: the map projection stretches
    // the ground towards the poles.
    private static double zoom(int metres, double lat) {
        double metresPerDp = (double) metres / SIDE_DP;
        double world = EARTH_CIRCUMFERENCE_M * Math.cos(Math.toRadians(lat)) / metresPerDp;
        return Math.log(world / WORLD_SIDE_DP) / Math.log(2);
    }
}
