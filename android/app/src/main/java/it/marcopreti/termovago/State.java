// What the recording service knows right now, read by the screen once a second.
// The service writes it and the screen reads it, both on the main thread: no synchronisation is needed.
package it.marcopreti.termovago;

import java.util.LinkedHashMap;
import java.util.Map;

final class State {

    // A thermometer heard nearby while none has been chosen yet.
    static final class Nearby {
        String model;
        Reading reading;
        int signal;
    }

    boolean active;
    String chosen;                       // address of the chosen thermometer, null while searching
    final Map<String, Nearby> nearby = new LinkedHashMap<>();

    Reading reading;                     // last reading of the chosen thermometer
    Integer battery;
    int signal;
    long lastSignalMs;                   // SystemClock.elapsedRealtime() of the last signal

    Double lat;                          // current position; null until GPS has a fix
    Double lon;
    Float accuracy;                      // metres
    long lastPositionMs;
    final MapWidth width = new MapWidth();   // how much ground the small map shows

    String file;                         // file name of the recording, null until it starts
    final Track track = new Track();     // the rows written so far
    boolean bluetoothOff;                // while true the thermometer cannot be heard; recording resumes by itself
    String error;                        // last problem to show, null if all is well
}
