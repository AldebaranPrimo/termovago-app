// One reading of a SwitchBot thermometer, taken from the data the thermometer broadcasts over Bluetooth to anyone listening (no
// pairing). Format: official document "meter.md" of OpenWonderLabs/SwitchBotAPI-BLE, section "Manufacturer Data", matching the
// pySwitchbot code used by Home Assistant.
// Pure Java, without Android classes: covered by ReadingTest.
package it.marcopreti.termovago;

import java.util.Locale;

final class Reading {

    // Manufacturer code in the Bluetooth advertisements of SwitchBot devices.
    static final int MANUFACTURER = 0x0969;

    private static final int MIN_LENGTH = 11;

    final String address;      // address of the thermometer, "AA:BB:CC:…"
    final int tenths;          // temperature in tenths of a degree Celsius: an integer, so comparisons are exact
    final int humidity;        // percentage

    private Reading(String address, int tenths, int humidity) {
        this.address = address;
        this.tenths = tenths;
        this.humidity = humidity;
    }

    double degrees() {
        return tenths / 10.0;
    }

    // Reads the manufacturer data as Android gives them, that is, without the two bytes of the manufacturer code.
    // Bytes 0-5 address; 8 tenths (low 4 bits); 9 whole degrees, with the high bit set to 1 if above zero; 10 humidity.
    // Returns null if the data are missing, too short or give impossible values.
    static Reading fromManufacturer(byte[] data) {
        if (data == null || data.length < MIN_LENGTH) {
            return null;
        }
        int decimals = data[8] & 0x0F;
        int humidity = data[10] & 0x7F;
        if (decimals > 9 || humidity > 100) {
            return null;
        }
        int tenths = (data[9] & 0x7F) * 10 + decimals;
        boolean aboveZero = (data[9] & 0x80) != 0;
        return new Reading(address(data), aboveZero ? tenths : -tenths, humidity);
    }

    // Model name from the first byte of the service data, or null if the device is not a thermometer: SwitchBot bulbs, curtains
    // and switches use the same manufacturer code too.
    static String model(byte[] service) {
        if (service == null || service.length < 3) {
            return null;
        }
        switch (service[0] & 0x7F) {
            case 'T':
            case 't': return "Meter";
            case 'i': return "Meter Plus";
            case 'w': return "Outdoor Meter";
            case '4': return "Meter Pro";
            case '5': return "Meter Pro CO2";
            default: return null;
        }
    }

    // Battery charge as a percentage, from the third byte of the service data.
    static int battery(byte[] service) {
        return service[2] & 0x7F;
    }

    private static String address(byte[] data) {
        return String.format(Locale.ROOT, "%02X:%02X:%02X:%02X:%02X:%02X",
                data[0], data[1], data[2], data[3], data[4], data[5]);
    }

    // The reverse: the six bytes of an address, to ask Android only for the advertisements of that thermometer.
    static byte[] addressBytes(String address) {
        String[] parts = address.split(":");
        byte[] result = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            result[i] = (byte) Integer.parseInt(parts[i], 16);
        }
        return result;
    }
}
