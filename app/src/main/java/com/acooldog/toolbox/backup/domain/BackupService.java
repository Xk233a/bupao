package com.acooldog.toolbox.backup.domain;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Orchestrates export and import of a backup envelope. Import order is fixed:
 * all routes are written first, then settings are applied, because settings may
 * reference route IDs (last route, mystery mappings) that must already exist.
 */
public final class BackupService {
    private static final String SIMULATION_LAST_ROUTE_ID = "route_last_id";
    private static final String SIMULATION_MYSTERY_MAPPINGS = "route_mystery_mappings_json";

    private final RouteTextStore routeTextStore;
    private final List<SettingsSnapshotStore> settingsStores;
    private final BackupEnvelopeCodec codec = new BackupEnvelopeCodec();

    public BackupService(RouteTextStore routeTextStore, List<SettingsSnapshotStore> settingsStores) {
        this.routeTextStore = routeTextStore;
        this.settingsStores = new ArrayList<>(settingsStores);
    }

    public String export() throws IOException {
        List<BackupEnvelope.SettingsEntry> settings = new ArrayList<>();
        for (SettingsSnapshotStore store : settingsStores) {
            Map<String, Object> snapshot = store.readSnapshot();
            store.validateSnapshot(snapshot);
            for (Map.Entry<String, Object> entry : snapshot.entrySet()) {
                String type = typeName(entry.getValue());
                if (type == null) {
                    continue;
                }
                settings.add(new BackupEnvelope.SettingsEntry(store.storeName(), entry.getKey(), type, entry.getValue()));
            }
        }
        List<BackupEnvelope.RouteEntry> routes = new ArrayList<>();
        for (Map.Entry<String, String> entry : routeTextStore.readAllRouteTexts().entrySet()) {
            routes.add(new BackupEnvelope.RouteEntry(entry.getKey(), entry.getValue()));
        }
        BackupEnvelope envelope = new BackupEnvelope(
                BackupEnvelope.CURRENT_VERSION,
                System.currentTimeMillis(),
                settings,
                routes
        );
        return codec.encode(envelope);
    }

    public PendingImport parse(String envelopeText) throws IOException {
        BackupEnvelope envelope = codec.decode(envelopeText);
        Set<String> resultingRouteIds = new HashSet<>(routeTextStore.listRouteIds());
        int overwritten = 0;
        for (BackupEnvelope.RouteEntry route : envelope.routes) {
            routeTextStore.validateRouteText(route.id, route.content);
            if (!resultingRouteIds.add(route.id)) {
                overwritten++;
            }
        }
        Map<String, Map<String, Object>> snapshots = new LinkedHashMap<>();
        int settingsCount = 0;
        for (SettingsSnapshotStore store : settingsStores) {
            Map<String, Object> values = new LinkedHashMap<>();
            for (BackupEnvelope.SettingsEntry entry : envelope.settings) {
                if (store.storeName().equals(entry.store) && store.includesKey(entry.key)) {
                    values.put(entry.key, entry.value);
                }
            }
            Map<String, Object> snapshot = Collections.unmodifiableMap(values);
            store.validateSnapshot(snapshot);
            snapshots.put(store.storeName(), snapshot);
            settingsCount += snapshot.size();
        }
        // Files already on the device remain available after import.
        List<String> warnings = collectDanglingRouteReferences(envelope, resultingRouteIds);
        return new PendingImport(envelope, snapshots, overwritten, settingsCount, warnings);
    }

    public ImportResult apply(PendingImport pending) throws IOException {
        // Routes first: settings may reference route IDs that must be in place.
        for (BackupEnvelope.RouteEntry route : pending.envelope.routes) {
            routeTextStore.writeRouteText(route.id, route.content);
        }
        int settingsApplied = 0;
        for (SettingsSnapshotStore store : settingsStores) {
            Map<String, Object> values = pending.snapshots.get(store.storeName());
            store.applySnapshot(values);
            settingsApplied += values.size();
        }
        return new ImportResult(
                pending.routeCount,
                pending.overwrittenRouteCount,
                settingsApplied,
                pending.warnings
        );
    }

    private List<String> collectDanglingRouteReferences(BackupEnvelope envelope, Set<String> routeIds) {
        List<String> warnings = new ArrayList<>();
        for (BackupEnvelope.SettingsEntry entry : envelope.settings) {
            if (!BackupEnvelopeCodec.STORE_SIMULATION.equals(entry.store)) {
                continue;
            }
            if (SIMULATION_LAST_ROUTE_ID.equals(entry.key)) {
                String routeId = String.valueOf(entry.value);
                if (!routeId.isEmpty() && !routeIds.contains(routeId)) {
                    warnings.add("上次选择的路线缺失: " + routeId);
                }
            } else if (SIMULATION_MYSTERY_MAPPINGS.equals(entry.key)) {
                collectMissingMappingRouteIds(String.valueOf(entry.value), routeIds, warnings);
            }
        }
        return warnings;
    }

    private void collectMissingMappingRouteIds(String mappingsJson, Set<String> routeIds, List<String> warnings) {
        if (mappingsJson == null || mappingsJson.isEmpty()) {
            return;
        }
        try {
            JSONArray array = new JSONArray(mappingsJson);
            for (int index = 0; index < array.length(); index++) {
                JSONObject item = array.optJSONObject(index);
                if (item == null) {
                    continue;
                }
                String routeId = item.optString("routeId", "");
                String checkpointName = item.optString("checkpointName", "");
                if (!routeId.isEmpty() && !routeIds.contains(routeId)) {
                    warnings.add("映射「" + checkpointName + "」的路线缺失: " + routeId);
                }
            }
        } catch (JSONException ignored) {
            // Malformed mapping cache is treated as absent.
        }
    }

    private static String typeName(Object value) {
        if (value instanceof String) {
            return "string";
        }
        if (value instanceof Integer) {
            return "int";
        }
        if (value instanceof Long) {
            return "long";
        }
        if (value instanceof Float) {
            return "float";
        }
        if (value instanceof Boolean) {
            return "boolean";
        }
        return null;
    }

    public static final class PendingImport {
        private final BackupEnvelope envelope;
        private final Map<String, Map<String, Object>> snapshots;
        public final int routeCount;
        public final int overwrittenRouteCount;
        public final int settingsCount;
        public final List<String> warnings;

        private PendingImport(BackupEnvelope envelope, Map<String, Map<String, Object>> snapshots,
                              int overwrittenRouteCount, int settingsCount, List<String> warnings) {
            this.envelope = envelope;
            this.snapshots = snapshots;
            this.routeCount = envelope.routes.size();
            this.overwrittenRouteCount = overwrittenRouteCount;
            this.settingsCount = settingsCount;
            this.warnings = Collections.unmodifiableList(warnings);
        }
    }

    public static final class ImportResult {
        public final int routesImported;
        public final int routesOverwritten;
        public final int settingsApplied;
        public final List<String> warnings;

        ImportResult(int routesImported, int routesOverwritten, int settingsApplied, List<String> warnings) {
            this.routesImported = routesImported;
            this.routesOverwritten = routesOverwritten;
            this.settingsApplied = settingsApplied;
            this.warnings = warnings;
        }
    }
}
