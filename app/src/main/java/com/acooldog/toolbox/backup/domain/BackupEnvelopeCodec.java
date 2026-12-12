package com.acooldog.toolbox.backup.domain;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Encodes and decodes the backup envelope JSON. Route content stays an opaque string
 * both ways; only structural fields are validated.
 */
public final class BackupEnvelopeCodec {
    public static final String STORE_SIMULATION = "simulation";
    public static final String STORE_DEFAULT = "default";

    private static final String KEY_VERSION = "version";
    private static final String KEY_EXPORTED_AT = "exportedAt";
    private static final String KEY_SETTINGS = "settings";
    private static final String KEY_ROUTES = "routes";
    private static final String KEY_STORE = "store";
    private static final String KEY_KEY = "key";
    private static final String KEY_TYPE = "type";
    private static final String KEY_VALUE = "value";
    private static final String KEY_ID = "id";
    private static final String KEY_CONTENT = "content";

    public String encode(BackupEnvelope envelope) throws IOException {
        try {
            JSONObject root = new JSONObject();
            root.put(KEY_VERSION, envelope.version);
            root.put(KEY_EXPORTED_AT, envelope.exportedAt);

            JSONArray settingsArray = new JSONArray();
            for (BackupEnvelope.SettingsEntry entry : envelope.settings) {
                JSONObject item = new JSONObject();
                item.put(KEY_STORE, entry.store);
                item.put(KEY_KEY, entry.key);
                item.put(KEY_TYPE, entry.type);
                item.put(KEY_VALUE, entry.value);
                settingsArray.put(item);
            }
            root.put(KEY_SETTINGS, settingsArray);

            JSONArray routesArray = new JSONArray();
            for (BackupEnvelope.RouteEntry entry : envelope.routes) {
                JSONObject item = new JSONObject();
                item.put(KEY_ID, entry.id);
                item.put(KEY_CONTENT, entry.content);
                routesArray.put(item);
            }
            root.put(KEY_ROUTES, routesArray);
            return root.toString();
        } catch (JSONException exception) {
            throw new IOException("Unable to encode backup envelope", exception);
        }
    }

    public BackupEnvelope decode(String text) throws IOException {
        try {
            JSONObject root = new JSONObject(text == null ? "" : text.trim());
            int version = root.optInt(KEY_VERSION, -1);
            if (version != BackupEnvelope.CURRENT_VERSION) {
                throw new IOException("Unsupported backup version: " + version);
            }
            long exportedAt = root.optLong(KEY_EXPORTED_AT, 0L);

            List<BackupEnvelope.SettingsEntry> settings = new ArrayList<>();
            JSONArray settingsArray = root.optJSONArray(KEY_SETTINGS);
            if (settingsArray != null) {
                for (int index = 0; index < settingsArray.length(); index++) {
                    JSONObject item = settingsArray.optJSONObject(index);
                    if (item == null) {
                        throw new IOException("Malformed settings entry at " + index);
                    }
                    settings.add(decodeSettingsEntry(item, index));
                }
            }

            List<BackupEnvelope.RouteEntry> routes = new ArrayList<>();
            Set<String> seenIds = new HashSet<>();
            JSONArray routesArray = root.optJSONArray(KEY_ROUTES);
            if (routesArray != null) {
                for (int index = 0; index < routesArray.length(); index++) {
                    JSONObject item = routesArray.optJSONObject(index);
                    if (item == null) {
                        throw new IOException("Malformed route entry at " + index);
                    }
                    String id = item.optString(KEY_ID, null);
                    if (id == null || id.isEmpty() || id.contains("/") || id.contains("\\")
                            || !id.endsWith(".json")) {
                        throw new IOException("Invalid route ID in backup: " + id);
                    }
                    if (!seenIds.add(id)) {
                        throw new IOException("Duplicate route ID in backup: " + id);
                    }
                    if (!item.has(KEY_CONTENT)) {
                        throw new IOException("Route entry missing content: " + id);
                    }
                    routes.add(new BackupEnvelope.RouteEntry(id, item.getString(KEY_CONTENT)));
                }
            }

            return new BackupEnvelope(version, exportedAt, settings, routes);
        } catch (JSONException exception) {
            throw new IOException("Unable to parse backup envelope", exception);
        }
    }

    private BackupEnvelope.SettingsEntry decodeSettingsEntry(JSONObject item, int index) throws IOException {
        String store = item.optString(KEY_STORE, "");
        if (!STORE_SIMULATION.equals(store) && !STORE_DEFAULT.equals(store)) {
            throw new IOException("Unknown settings store at " + index + ": " + store);
        }
        String key = item.optString(KEY_KEY, "");
        if (key.isEmpty()) {
            throw new IOException("Missing settings key at " + index);
        }
        String type = item.optString(KEY_TYPE, "");
        if (!item.has(KEY_VALUE)) {
            throw new IOException("Missing settings value at " + index);
        }
        Object raw;
        try {
            raw = item.get(KEY_VALUE);
        } catch (JSONException exception) {
            throw new IOException("Missing settings value at " + index, exception);
        }
        Object value = decodeTypedValue(type, raw, index);
        return new BackupEnvelope.SettingsEntry(store, key, type, value);
    }

    private Object decodeTypedValue(String type, Object raw, int index) throws IOException {
        if (raw == JSONObject.NULL) {
            throw new IOException("Null settings value at " + index);
        }
        switch (type) {
            case "string":
                if (raw instanceof String) {
                    return raw;
                }
                break;
            case "boolean":
                if (raw instanceof Boolean) {
                    return raw;
                }
                break;
            case "int":
                // org.json parses JSON numbers leniently (Integer / Long / BigDecimal),
                // so numeric types accept any Number and convert via their own lens.
                if (raw instanceof Integer) {
                    return raw;
                }
                if (raw instanceof Long) {
                    long value = (Long) raw;
                    if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
                        throw new IOException("Value out of int range at " + index);
                    }
                    return (int) value;
                }
                if (raw instanceof java.math.BigDecimal) {
                    try {
                        return ((java.math.BigDecimal) raw).intValueExact();
                    } catch (ArithmeticException exception) {
                        throw new IOException("Non-integral value for type int at " + index);
                    }
                }
                break;
            case "long":
                if (raw instanceof Long || raw instanceof Integer) {
                    return ((Number) raw).longValue();
                }
                if (raw instanceof java.math.BigDecimal) {
                    try {
                        return ((java.math.BigDecimal) raw).longValueExact();
                    } catch (ArithmeticException exception) {
                        throw new IOException("Non-integral value for type long at " + index);
                    }
                }
                break;
            case "float":
                if (raw instanceof Float || raw instanceof Double
                        || raw instanceof Integer || raw instanceof Long
                        || raw instanceof java.math.BigDecimal) {
                    return ((Number) raw).floatValue();
                }
                break;
            default:
                throw new IOException("Unknown settings type at " + index + ": " + type);
        }
        throw new IOException("Value does not match declared type " + type + " at " + index);
    }
}
