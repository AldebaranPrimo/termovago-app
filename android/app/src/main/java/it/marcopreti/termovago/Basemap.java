// The basemap of a map: OpenTopoMap, topographic, as long as there is a connection; offline, in the areas downloaded beforehand,
// the OpenFreeMap map, simpler and without contour lines. Outside those areas it stays OpenTopoMap, of which the phone remembers
// the places already viewed. The drawings of the two basemaps are in
// assets/basemap.json: those of the downloaded map have a name starting with "d_". Which one to show is checked every time the
// map stops moving.
package it.marcopreti.termovago;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.layers.Layer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;

final class Basemap {

    private static final String TOPOGRAPHIC = "topographic";
    private static final String DOWNLOADED = "downloaded";
    private static final String PREFIX = "d_";

    final Style style;
    private final Context context;
    private final MapLibreMap map;
    private final List<Tiles.Area> areas;
    private boolean downloadedInUse = false;

    // Sets the basemap and hands it over when it is ready. Everything that describes it is in the app, so it works offline too.
    static void prepare(Context c, MapLibreMap map, Consumer<Basemap> ready) {
        map.setStyle(new Style.Builder().fromJson(description(c)), s -> {
            Basemap basemap = new Basemap(c, map, s);
            basemap.choose();
            map.addOnCameraIdleListener(basemap::choose);
            ready.accept(basemap);
        });
    }

    private Basemap(Context c, MapLibreMap map, Style style) {
        this.context = c;
        this.map = map;
        this.style = style;
        this.areas = OfflineMap.areas(c);
    }

    static boolean online(Context c) {
        ConnectivityManager networks = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities network = networks.getNetworkCapabilities(networks.getActiveNetwork());
        return network != null && network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    private void choose() {
        LatLng centre = map.getCameraPosition().target;
        if (areas.isEmpty() || centre == null || !style.isFullyLoaded()) {
            return;
        }
        boolean covered = areas.stream().anyMatch(z -> z.contains(centre.getLatitude(), centre.getLongitude()));
        boolean downloaded = covered && !online(context);
        if (downloaded == downloadedInUse) {
            return;
        }
        downloadedInUse = downloaded;
        for (Layer layer : style.getLayers()) {
            if (layer.getId().equals(TOPOGRAPHIC)) {
                layer.setProperties(PropertyFactory.visibility(downloaded ? Property.NONE : Property.VISIBLE));
            } else if (layer.getId().startsWith(PREFIX)) {
                layer.setProperties(PropertyFactory.visibility(downloaded ? Property.VISIBLE : Property.NONE));
            }
        }
    }

    // The description for MapLibre: it starts with the topographic one. The layers of the downloaded map are there only if its
    // file exists, and while hidden they cost nothing.
    private static String description(Context c) {
        try (InputStream text = c.getAssets().open("basemap.json")) {
            JSONObject whole = new JSONObject(new String(text.readAllBytes(), StandardCharsets.UTF_8));
            File file = OfflineMap.file(c);
            if (file == null) {
                whole.getJSONObject("sources").remove(DOWNLOADED);
            } else {
                whole.getJSONObject("sources").getJSONObject(DOWNLOADED).put("url", "mbtiles://" + file.getAbsolutePath());
            }
            JSONArray layers = new JSONArray();
            JSONArray planned = whole.getJSONArray("layers");
            for (int i = 0; i < planned.length(); i++) {
                JSONObject layer = planned.getJSONObject(i);
                if (layer.getString("id").startsWith(PREFIX)) {
                    if (file == null) {
                        continue;
                    }
                    if (!layer.has("layout")) {
                        layer.put("layout", new JSONObject());
                    }
                    layer.getJSONObject("layout").put("visibility", "none");
                }
                layers.put(layer);
            }
            return whole.put("layers", layers).toString();
        } catch (IOException | JSONException e) {
            throw new IllegalStateException(e);   // the file is inside the app: if it is missing, the app was built wrong
        }
    }
}
