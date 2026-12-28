// "Install on watch": finds the connected Wear OS watches that do not have Termovago yet, and opens its Play Store page on them, where
// the user taps "Install". Google Play does not let an app install itself on another device. A watch with the app is recognised by
// the capability it declares (res/values/wear.xml in the :wear module, same name as CAPABILITY: change them together); Google's
// services only see it if the two apps have the same package name and the same signature, so an app installed from the PC does
// not recognise the one from the Play Store.
package it.marcopreti.termovago;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import androidx.wear.remote.interactions.RemoteActivityHelper;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.CapabilityClient;
import com.google.android.gms.wearable.CapabilityInfo;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

final class WatchInstall {

    private static final String CAPABILITY = "termovago_watch";

    private WatchInstall() {
    }

    // Gives, on the main thread, the ids of the connected watches without the app; empty if there are none. Without Google Play
    // services, or if they cannot tell, it gives nothing: the button simply does not appear.
    static void findWatchesWithoutApp(Activity a, Consumer<Set<String>> found) {
        Task<List<Node>> connected = Wearable.getNodeClient(a).getConnectedNodes();
        Task<CapabilityInfo> withApp = Wearable.getCapabilityClient(a).getCapability(CAPABILITY, CapabilityClient.FILTER_ALL);
        Tasks.whenAll(connected, withApp).addOnSuccessListener(a, done ->
                found.accept(without(ids(connected.getResult()), ids(withApp.getResult().getNodes()))));
    }

    // The connected watches, minus those that already have the app.
    static Set<String> without(Set<String> connected, Set<String> withApp) {
        Set<String> missing = new HashSet<>(connected);
        missing.removeAll(withApp);
        return missing;
    }

    private static Set<String> ids(Iterable<Node> nodes) {
        Set<String> ids = new HashSet<>();
        for (Node node : nodes) {
            ids.add(node.getId());
        }
        return ids;
    }

    // Opens the Play Store on each of the given watches, and says on the phone whether it worked.
    static void openPlayStore(Context c, Set<String> watches) {
        Context app = c.getApplicationContext();
        Intent page = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + app.getPackageName()))
                .addCategory(Intent.CATEGORY_BROWSABLE);
        RemoteActivityHelper helper = new RemoteActivityHelper(app, app.getMainExecutor());
        for (String watch : watches) {
            ListenableFuture<Void> sent = helper.startRemoteActivity(page, watch);
            sent.addListener(() -> {
                int phrase = R.string.watch_opened;
                try {
                    sent.get();
                } catch (ExecutionException | InterruptedException e) {
                    Log.w("Termovago", "Play Store on the watch", e);
                    phrase = R.string.watch_not_reached;
                }
                Toast.makeText(app, phrase, Toast.LENGTH_LONG).show();
            }, app.getMainExecutor());
        }
    }
}
