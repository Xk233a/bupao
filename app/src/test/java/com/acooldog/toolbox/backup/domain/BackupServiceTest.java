package com.acooldog.toolbox.backup.domain;

import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class BackupServiceTest {
    private static final String ROUTE_A = "{\"version\":1,\"name\":\"a\",\"createdAt\":1,"
            + "\"points\":[{\"bdLongitude\":116.4,\"bdLatitude\":39.9,\"wgsLongitude\":116.39,"
            + "\"wgsLatitude\":39.89,\"altitude\":50},{\"bdLongitude\":116.41,\"bdLatitude\":39.91,"
            + "\"wgsLongitude\":116.40,\"wgsLatitude\":39.90,\"altitude\":51}]}";
    private static final String ROUTE_B = "{\"version\":1,\"name\":\"b\",\"createdAt\":2,"
            + "\"points\":[{\"bdLongitude\":116.4,\"bdLatitude\":39.9,\"wgsLongitude\":116.39,"
            + "\"wgsLatitude\":39.89,\"altitude\":50},{\"bdLongitude\":116.41,\"bdLatitude\":39.91,"
            + "\"wgsLongitude\":116.40,\"wgsLatitude\":39.90,\"altitude\":51}]}";

    private RecordingRouteTextStore routeStore;
    private RecordingSettingsStore simulationStore;
    private RecordingSettingsStore defaultStore;
    private List<String> callLog;
    private BackupService service;

    @Before public void setUp() {
        callLog = new ArrayList<>();
        routeStore = new RecordingRouteTextStore(callLog);
        simulationStore = new RecordingSettingsStore("simulation", callLog);
        defaultStore = new RecordingSettingsStore("default", callLog);
        service = new BackupService(routeStore, Arrays.asList(simulationStore, defaultStore));
    }

    @Test public void failedBatchRestoresOriginal() throws Exception {
        routeStore.routes.put("a.route.json", "old");
        routeStore.failSecond = true;
        assertThrows(IOException.class, () -> service.apply(service.parse(envelope(ROUTE_A, ROUTE_B))));
        assertEquals(java.util.Collections.singletonMap("a.route.json", "old"), routeStore.routes);
    }

    @Test public void secondStoreFailureRestoresBothStoresAndRemovesNewFiles() throws Exception {
        simulationStore.values.put("route_mode", "old");
        defaultStore.values.put("setting_walk", "1.1");
        defaultStore.failOnce = true;
        assertThrows(IOException.class, () -> service.apply(service.parse(envelope(ROUTE_A, ROUTE_B))));
        assertEquals("old", simulationStore.values.get("route_mode"));
        assertEquals("1.1", defaultStore.values.get("setting_walk"));
        assertTrue(routeStore.routes.isEmpty());
    }

    @Test public void encodedBytesRespectLimit() throws Exception {
        routeStore.routes.put("a.route.json", "中文");
        int size = service.export().getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        assertThrows(IOException.class, () -> service.exportTo(new java.io.ByteArrayOutputStream(), size - 1));
    }

    @Test public void exportContainsAllRoutesAndSettings() throws Exception {
        routeStore.routes.put("a.route.json", ROUTE_A);
        routeStore.routes.put("b.route.json", ROUTE_B);
        simulationStore.values.put("route_mode", "speed");
        defaultStore.values.put("setting_walk", "1.2");

        BackupEnvelope envelope = new BackupEnvelopeCodec().decode(service.export());

        assertEquals(2, envelope.routes.size());
        assertEquals(ROUTE_A, envelope.routes.get(0).content);
        assertEquals(ROUTE_B, envelope.routes.get(1).content);
        assertEquals(2, envelope.settings.size());
        assertTrue(containsSetting(envelope, "simulation", "route_mode", "speed"));
        assertTrue(containsSetting(envelope, "default", "setting_walk", "1.2"));
    }

    @Test public void parseCountsNewAndOverwrittenRoutes() throws Exception {
        routeStore.routes.put("a.route.json", ROUTE_A);
        String envelope = envelope(ROUTE_A, ROUTE_B);

        BackupService.PendingImport pending = service.parse(envelope);

        assertEquals(2, pending.routeCount);
        assertEquals(1, pending.overwrittenRouteCount);
        assertEquals(2, pending.settingsCount);
    }

    @Test public void parseRejectsUnsupportedVersion() {
        String envelope = "{\"version\":2,\"routes\":[]}";
        assertThrows(IOException.class, () -> service.parse(envelope));
    }

    @Test public void parseRejectsBadSecondRouteBeforeAnyWrites() {
        routeStore.rejectContent = "bad route";
        assertThrows(IOException.class, () -> service.parse(envelope(ROUTE_A, "bad route")));
        assertEquals(Arrays.asList("validate:a.route.json", "validate:b.route.json"), callLog);
        assertTrue(routeStore.routes.isEmpty());
    }

    @Test public void parseValidatesAllSettingsStoresBeforeAnyWrites() {
        defaultStore.expectedTypes.put("setting_walk", Boolean.class);
        assertThrows(IOException.class, () -> service.parse(envelope(ROUTE_A, ROUTE_B)));
        assertEquals(Arrays.asList("validate:a.route.json", "validate:b.route.json",
                "validate:simulation", "validate:default"), callLog);
        assertTrue(routeStore.routes.isEmpty());
        assertFalse(simulationStore.applied);
        assertFalse(defaultStore.applied);
    }

    @Test public void applyWritesRoutesBeforeSettings() throws Exception {
        String envelope = envelope(ROUTE_A, ROUTE_B);
        BackupService.ImportResult result = service.apply(service.parse(envelope));

        assertEquals(2, result.routesImported);
        assertEquals(0, result.routesOverwritten);
        assertEquals(2, result.settingsApplied);
        assertTrue(result.warnings.isEmpty());
        assertTrue(simulationStore.applied);
        assertTrue(defaultStore.applied);

        // Every route write must appear before any settings apply in the call log.
        int firstSettingsApply = Integer.MAX_VALUE;
        for (int index = 0; index < callLog.size(); index++) {
            if (callLog.get(index).startsWith("apply:")) {
                firstSettingsApply = Math.min(firstSettingsApply, index);
            }
        }
        for (int index = 0; index < callLog.size(); index++) {
            if (callLog.get(index).startsWith("write:")) {
                assertTrue("route write after settings apply: " + callLog,
                        index < firstSettingsApply);
            }
        }
    }

    @Test public void applyOverwritesRoutesAndCounts() throws Exception {
        routeStore.routes.put("a.route.json", "old content");
        String envelope = envelope(ROUTE_A, ROUTE_B);

        BackupService.ImportResult result = service.apply(service.parse(envelope));

        assertEquals(2, result.routesImported);
        assertEquals(1, result.routesOverwritten);
        assertEquals(ROUTE_A, routeStore.routes.get("a.route.json"));
    }

    @Test public void parseReportsDanglingRouteReferences() throws Exception {
        String mappings = "[{\"checkpointName\":\"cp\",\"routeId\":\"ghost.json\"},"
                + "{\"checkpointName\":\"cp2\",\"routeId\":\"a.route.json\"}]";
        String envelope = "{\"version\":1,\"settings\":["
                + "{\"store\":\"simulation\",\"key\":\"route_last_id\",\"type\":\"string\",\"value\":\"missing.json\"},"
                + "{\"store\":\"simulation\",\"key\":\"route_mystery_mappings_json\",\"type\":\"string\","
                + "\"value\":" + quote(mappings) + "}],"
                + "\"routes\":[{\"id\":\"a.route.json\",\"content\":" + quote(ROUTE_A) + "}]}";

        BackupService.PendingImport pending = service.parse(envelope);

        assertEquals(2, pending.warnings.size());
        assertTrue(pending.warnings.get(0).contains("missing.json"));
        assertTrue(pending.warnings.get(1).contains("ghost.json"));
    }

    @Test public void applyReturnsWarningsForMissingReferences() throws Exception {
        String envelope = "{\"version\":1,\"settings\":["
                + "{\"store\":\"simulation\",\"key\":\"route_last_id\",\"type\":\"string\",\"value\":\"ghost.json\"}],"
                + "\"routes\":[]}";
        BackupService.ImportResult result = service.apply(service.parse(envelope));
        assertEquals(1, result.warnings.size());
        assertTrue(result.warnings.get(0).contains("ghost.json"));
    }

    @Test public void existingRoutesRemainValidReferencesAfterImport() throws Exception {
        routeStore.routes.put("local.json", ROUTE_A);
        String mappings = "[{\"checkpointName\":\"cp\",\"routeId\":\"local.json\"}]";
        String envelope = "{\"version\":1,\"settings\":["
                + "{\"store\":\"simulation\",\"key\":\"route_last_id\",\"type\":\"string\",\"value\":\"local.json\"},"
                + "{\"store\":\"simulation\",\"key\":\"route_mystery_mappings_json\",\"type\":\"string\",\"value\":"
                + quote(mappings) + "}]}";

        assertTrue(service.apply(service.parse(envelope)).warnings.isEmpty());
        assertEquals(ROUTE_A, routeStore.routes.get("local.json"));
    }

    @Test public void applyPassesTypedValuesToStores() throws Exception {
        String envelope = "{\"version\":1,\"settings\":["
                + "{\"store\":\"simulation\",\"key\":\"nmea_satellite_count\",\"type\":\"int\",\"value\":8},"
                + "{\"store\":\"default\",\"key\":\"setting_log_off\",\"type\":\"boolean\",\"value\":true}],"
                + "\"routes\":[]}";

        service.apply(service.parse(envelope));

        assertEquals(Integer.valueOf(8), simulationStore.appliedValues.get("nmea_satellite_count"));
        assertEquals(Boolean.TRUE, defaultStore.appliedValues.get("setting_log_off"));
    }

    private boolean containsSetting(BackupEnvelope envelope, String store, String key, Object value) {
        for (BackupEnvelope.SettingsEntry entry : envelope.settings) {
            if (entry.store.equals(store) && entry.key.equals(key) && entry.value.equals(value)) {
                return true;
            }
        }
        return false;
    }

    private String envelope(String routeA, String routeB) {
        return "{\"version\":1,\"settings\":["
                + "{\"store\":\"simulation\",\"key\":\"route_mode\",\"type\":\"string\",\"value\":\"speed\"},"
                + "{\"store\":\"default\",\"key\":\"setting_walk\",\"type\":\"string\",\"value\":\"1.2\"}],"
                + "\"routes\":["
                + "{\"id\":\"a.route.json\",\"content\":" + quote(routeA) + "},"
                + "{\"id\":\"b.route.json\",\"content\":" + quote(routeB) + "}]}";
    }

    private static String quote(String raw) {
        return "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static final class RecordingRouteTextStore implements RouteTextStore {
        final Map<String, String> routes = new LinkedHashMap<>();
        String rejectContent;
        private final List<String> callLog;

        RecordingRouteTextStore(List<String> callLog) {
            this.callLog = callLog;
        }

        @Override public List<String> listRouteIds() {
            return new ArrayList<>(routes.keySet());
        }

        private Map<String, String> before;
        private String settings;
        boolean failSecond;
        @Override public String readRouteText(String id) { return routes.get(id); }
        @Override public void begin(List<String> ids, String text) {
            before = new LinkedHashMap<>(routes);
            settings = text;
        }
        @Override public void commit() { before = null; }
        @Override public void recover(SettingsRestore restore) throws IOException {
            if (before == null) return;
            routes.clear();
            routes.putAll(before);
            restore.apply(settings);
            commit();
        }

        @Override public void validateRouteText(String routeId, String content) throws IOException {
            callLog.add("validate:" + routeId);
            if (content.equals(rejectContent)) {
                throw new IOException("Invalid route");
            }
        }

        @Override public void writeRouteText(String routeId, String content) throws IOException {
            if (failSecond && routeId.startsWith("b.")) throw new IOException("write failed");
            callLog.add("write:" + routeId);
            routes.put(routeId, content);
        }
    }

    private static final class RecordingSettingsStore implements SettingsSnapshotStore {
        final String name;
        final Map<String, Object> values = new LinkedHashMap<>();
        final Map<String, Class<?>> expectedTypes = new LinkedHashMap<>();
        private final List<String> callLog;
        Map<String, Object> appliedValues;
        boolean applied;
        boolean failOnce;

        RecordingSettingsStore(String name, List<String> callLog) {
            this.name = name;
            this.callLog = callLog;
        }

        @Override public String storeName() {
            return name;
        }

        @Override public Map<String, Object> readSnapshot() {
            return new LinkedHashMap<>(values);
        }

        @Override public void validateSnapshot(Map<String, Object> snapshot) throws IOException {
            callLog.add("validate:" + name);
            for (Map.Entry<String, Class<?>> expected : expectedTypes.entrySet()) {
                if (!expected.getValue().isInstance(snapshot.get(expected.getKey()))) {
                    throw new IOException("Wrong preference type");
                }
            }
        }

        @Override public void applySnapshot(Map<String, Object> snapshotValues) throws IOException {
            callLog.add("apply:" + name);
            appliedValues = new LinkedHashMap<>(snapshotValues);
            values.clear();
            values.putAll(snapshotValues);
            applied = true;
            if (failOnce) {
                failOnce = false;
                throw new IOException("commit failed");
            }
        }
    }
}
