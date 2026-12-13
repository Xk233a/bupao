package com.acooldog.toolbox.backup.domain;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.json.JSONObject;

import static org.junit.Assert.*;

public class BackupEnvelopeCodecTest {
    private static final String ROUTE_A = "{\"version\":1,\"name\":\"操场外圈\",\"createdAt\":1,"
            + "\"points\":[{\"bdLongitude\":116.4,\"bdLatitude\":39.9,\"wgsLongitude\":116.39,"
            + "\"wgsLatitude\":39.89,\"altitude\":50},{\"bdLongitude\":116.41,\"bdLatitude\":39.91,"
            + "\"wgsLongitude\":116.40,\"wgsLatitude\":39.90,\"altitude\":51}]}";
    private static final String ROUTE_B = "[{\"bdLongitude\":116.4,\"bdLatitude\":39.9,"
            + "\"wgsLongitude\":116.39,\"wgsLatitude\":39.89,\"altitude\":50},"
            + "{\"bdLongitude\":116.41,\"bdLatitude\":39.91,\"wgsLongitude\":116.40,"
            + "\"wgsLatitude\":39.90,\"altitude\":51}]";

    private final BackupEnvelopeCodec codec = new BackupEnvelopeCodec();

    private BackupEnvelope sampleEnvelope() {
        List<BackupEnvelope.SettingsEntry> settings = Arrays.asList(
                new BackupEnvelope.SettingsEntry("simulation", "route_mode", "string", "speed"),
                new BackupEnvelope.SettingsEntry("default", "setting_log_off", "boolean", Boolean.TRUE)
        );
        List<BackupEnvelope.RouteEntry> routes = Arrays.asList(
                new BackupEnvelope.RouteEntry("route_a.route.json", ROUTE_A),
                new BackupEnvelope.RouteEntry("route_b.json", ROUTE_B)
        );
        return new BackupEnvelope(1, 1734096000000L, settings, routes);
    }

    @Test public void roundTripPreservesRouteContentBytes() throws Exception {
        String encoded = codec.encode(sampleEnvelope());
        BackupEnvelope decoded = codec.decode(encoded);
        assertEquals(2, decoded.routes.size());
        assertEquals("route_a.route.json", decoded.routes.get(0).id);
        assertEquals(ROUTE_A, decoded.routes.get(0).content);
        assertEquals(ROUTE_B, decoded.routes.get(1).content);
        assertEquals(1, decoded.version);
    }

    @Test public void typedSettingsValuesRoundTrip() throws Exception {
        List<BackupEnvelope.SettingsEntry> settings = Arrays.asList(
                new BackupEnvelope.SettingsEntry("simulation", "route_speed_float", "boolean", Boolean.TRUE),
                new BackupEnvelope.SettingsEntry("simulation", "nmea_satellite_count", "int", Integer.valueOf(8)),
                new BackupEnvelope.SettingsEntry("simulation", "route_intensity_frequency", "float", Float.valueOf(0.35f)),
                new BackupEnvelope.SettingsEntry("simulation", "created", "long", Long.valueOf(123456789L)),
                new BackupEnvelope.SettingsEntry("default", "setting_walk", "string", "1.2")
        );
        BackupEnvelope envelope = new BackupEnvelope(1, 0L, settings, new ArrayList<>());
        BackupEnvelope decoded = codec.decode(codec.encode(envelope));
        assertEquals(5, decoded.settings.size());
        for (BackupEnvelope.SettingsEntry entry : decoded.settings) {
            BackupEnvelope.SettingsEntry expected = find(settings, entry.key);
            assertEquals(expected.type, entry.type);
            assertEquals(expected.store, entry.store);
            assertEquals(expected.value, entry.value);
        }
    }

    @Test public void decodeRejectsMissingOrUnsupportedVersion() {
        assertThrows(IOException.class, () -> codec.decode("{\"routes\":[]}"));
        assertThrows(IOException.class, () -> codec.decode("{\"version\":0,\"routes\":[]}"));
        assertThrows(IOException.class, () -> codec.decode("{\"version\":2,\"routes\":[]}"));
        assertThrows(IOException.class, () -> codec.decode("not json"));
    }

    @Test public void decodeRejectsMalformedRouteEntries() {
        assertThrows(IOException.class, () -> codec.decode(
                "{\"version\":1,\"routes\":[{\"id\":\"noextension\",\"content\":\"{}\"}]}"));
        assertThrows(IOException.class, () -> codec.decode(
                "{\"version\":1,\"routes\":[{\"id\":\"a.json\"}]}"));
        assertThrows(IOException.class, () -> codec.decode(
                "{\"version\":1,\"routes\":[{\"id\":\"../escape.json\",\"content\":\"{}\"}]}"));
    }

    @Test public void decodeRejectsDuplicateRouteIds() {
        String json = "{\"version\":1,\"routes\":[{\"id\":\"a.json\",\"content\":\"[]\"},"
                + "{\"id\":\"a.json\",\"content\":\"[]\"}]}";
        assertThrows(IOException.class, () -> codec.decode(json));
    }

    @Test public void envelopeCopiesInputLists() {
        BackupEnvelope sample = sampleEnvelope();
        List<BackupEnvelope.SettingsEntry> settings = new ArrayList<>(sample.settings);
        List<BackupEnvelope.RouteEntry> routes = new ArrayList<>(sample.routes);
        BackupEnvelope envelope = new BackupEnvelope(1, 0, settings, routes);
        settings.clear();
        routes.clear();
        assertEquals(sample.settings, envelope.settings);
        assertEquals(sample.routes, envelope.routes);
        assertThrows(UnsupportedOperationException.class, envelope.settings::clear);
        assertThrows(UnsupportedOperationException.class, envelope.routes::clear);
    }

    @Test public void acceptsIntegralDecimalsFromDesktopAndAndroidJson() throws Exception {
        assertEquals(1, codec.decode(setting("int", "1.0")).settings.get(0).value);
        assertEquals(1L, codec.decode(setting("long", "1.0")).settings.get(0).value);
        assertEquals(1, BackupEnvelopeCodec.decodeTypedValue("int", 1.0, 0));
        assertEquals(Long.MIN_VALUE, BackupEnvelopeCodec.decodeTypedValue("long", -0x1.0p63, 0));
        assertThrows(IOException.class, () -> BackupEnvelopeCodec.decodeTypedValue("long", 0x1.0p63, 0));
        assertThrows(IOException.class, () -> BackupEnvelopeCodec.decodeTypedValue("int", 2147483648.0, 0));
        assertThrows(IOException.class, () -> BackupEnvelopeCodec.decodeTypedValue("int", 1.5, 0));
    }

    @Test public void rejectsNonFiniteFloatValues() {
        for (String value : Arrays.asList("NaN", "Infinity", "-Infinity", "1e39")) {
            assertThrows(IOException.class, () -> codec.decode(setting("float", value)));
        }
        for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThrows(IOException.class, () -> BackupEnvelopeCodec.decodeTypedValue("float", value, 0));
        }
    }

    @Test public void rejectsBlankDotAndControlCharacterRouteIds() {
        for (String id : Arrays.asList(".", "..", ".json", "..json", "...json", " .json", "　.json", "a\n.json")) {
            String text = "{\"version\":1,\"routes\":[{\"id\":" + JSONObject.quote(id) + ",\"content\":\"[]\"}]}";
            assertThrows(id, IOException.class, () -> codec.decode(text));
        }
    }

    @Test public void rejectsDuplicateKeysWithinSameStore() throws Exception {
        String entry = "{\"store\":\"default\",\"key\":\"k\",\"type\":\"boolean\",\"value\":true}";
        String prefix = "{\"version\":1,\"settings\":[";
        assertThrows(IOException.class, () -> codec.decode(prefix + entry + "," + entry + "]}"));
        assertEquals(2, codec.decode(prefix + entry + "," + entry.replace("default", "simulation") + "]}").settings.size());
    }

    @Test public void rejectsWrongArrayOrRouteContentTypesAndTrailingData() {
        assertThrows(IOException.class, () -> codec.decode("{\"version\":1,\"settings\":{}}"));
        assertThrows(IOException.class, () -> codec.decode("{\"version\":1,\"routes\":null}"));
        assertThrows(IOException.class, () -> codec.decode(
                "{\"version\":1,\"routes\":[{\"id\":\"a.json\",\"content\":[] }]}"));
        assertThrows(IOException.class, () -> codec.decode("{\"version\":1} {}"));
    }

    private static String setting(String type, String value) {
        return "{\"version\":1,\"settings\":[{\"store\":\"simulation\",\"key\":\"k\",\"type\":\""
                + type + "\",\"value\":" + value + "}]}";
    }

    @Test public void decodeRejectsUnknownSettingsType() {
        String json = "{\"version\":1,\"settings\":[{\"store\":\"simulation\",\"key\":\"k\","
                + "\"type\":\"double\",\"value\":1.0}],\"routes\":[]}";
        assertThrows(IOException.class, () -> codec.decode(json));
    }

    @Test public void decodeRejectsNonObjectSettingsEntries() {
        String json = "{\"version\":1,\"settings\":[{\"store\":\"simulation\",\"key\":\"k\","
                + "\"type\":\"string\"}],\"routes\":[]}";
        assertThrows(IOException.class, () -> codec.decode(json));
    }

    @Test public void decodeToleratesUnknownTopLevelFieldsAndMissingArrays() throws Exception {
        BackupEnvelope decoded = codec.decode("{\"version\":1,\"futureField\":\"x\"}");
        assertEquals(1, decoded.version);
        assertTrue(decoded.routes.isEmpty());
        assertTrue(decoded.settings.isEmpty());
    }

    @Test public void decodeRejectsWrongStoreName() {
        String json = "{\"version\":1,\"settings\":[{\"store\":\"other\",\"key\":\"k\","
                + "\"type\":\"string\",\"value\":\"v\"}],\"routes\":[]}";
        assertThrows(IOException.class, () -> codec.decode(json));
    }

    private BackupEnvelope.SettingsEntry find(List<BackupEnvelope.SettingsEntry> entries, String key) {
        for (BackupEnvelope.SettingsEntry entry : entries) {
            if (entry.key.equals(key)) {
                return entry;
            }
        }
        throw new AssertionError("missing entry " + key);
    }
}
