// "Install on watch" is offered only for connected watches without the app, and the two apps use the same capability name.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

public class WatchInstallTest {

    @Test
    public void onlyConnectedWatchesWithoutTheApp() {
        assertEquals(Set.of(), WatchInstall.without(Set.of(), Set.of()));
        assertEquals(Set.of("a"), WatchInstall.without(Set.of("a"), Set.of()));
        assertEquals(Set.of(), WatchInstall.without(Set.of("a"), Set.of("a")));
        // "c" has the app but is not connected now.
        assertEquals(Set.of("b"), WatchInstall.without(Set.of("a", "b"), Set.of("a", "c")));
    }

    @Test
    public void sameCapabilityOnPhoneAndWatch() throws Exception {
        String phone = Files.readString(Path.of("src/main/java/it/marcopreti/termovago/WatchInstall.java"));
        String watch = Files.readString(Path.of("../wear/src/main/res/values/wear.xml"));
        String name = phone.replaceAll("(?s).*CAPABILITY = \"([^\"]+)\".*", "$1");
        assertTrue(name, watch.contains("<item>" + name + "</item>"));
    }
}
