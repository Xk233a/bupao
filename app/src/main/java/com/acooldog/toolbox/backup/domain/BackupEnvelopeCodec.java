package com.acooldog.toolbox.backup.domain;

import com.acooldog.toolbox.route.domain.repository.RouteFileId;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
            JSONTokener input = new JSONTokener(text == null ? "" : text);
            JSONObject root = new JSONObject(input);
            if (input.nextClean() != 0) {
                throw new IOException("Unexpected content after backup envelope");
            }
            int version = (Integer) decodeTypedValue("int", root.opt(KEY_VERSION), -1);
            if (version != BackupEnvelope.CURRENT_VERSION) {
                throw new IOException("Unsupported backup version: " + version);
            }
            long exportedAt = root.optLong(KEY_EXPORTED_AT, 0L);

            List<BackupEnvelope.SettingsEntry> settings = new ArrayList<>();
            Map<String, Set<String>> seenKeys = new HashMap<>();
            JSONArray settingsArray = optionalArray(root, KEY_SETTINGS);
            if (settingsArray != null) {
                for (int index = 0; index < settingsArray.length(); index++) {
                    JSONObject item = settingsArray.optJSONObject(index);
                    if (item == null) {
                        throw new IOException("Malformed settings entry at " + index);
                    }
                    BackupEnvelope.SettingsEntry entry = decodeSettingsEntry(item, index);
                    if (!seenKeys.computeIfAbsent(entry.store, store -> new HashSet<>()).add(entry.key)) {
                        throw new IOException("Duplicate settings key at " + index);
                    }
                    settings.add(entry);
                }
            }

            List<BackupEnvelope.RouteEntry> routes = new ArrayList<>();
            Set<String> seenIds = new HashSet<>();
            JSONArray routesArray = optionalArray(root, KEY_ROUTES);
            if (routesArray != null) {
                for (int index = 0; index < routesArray.length(); index++) {
                    JSONObject item = routesArray.optJSONObject(index);
                    if (item == null) {
                        throw new IOException("Malformed route entry at " + index);
                    }
                    String id = requiredString(item, KEY_ID);
                    if (!RouteFileId.isValid(id)) {
                        throw new IOException("Invalid route ID at " + index);
                    }
                    if (!seenIds.add(id)) {
                        throw new IOException("Duplicate route ID in backup: " + id);
                    }
                    routes.add(new BackupEnvelope.RouteEntry(id, requiredString(item, KEY_CONTENT)));
                }
            }

            return new BackupEnvelope(version, exportedAt, settings, routes);
        } catch (JSONException exception) {
            throw new IOException("Unable to parse backup envelope", exception);
        }
    }

    private static JSONArray optionalArray(JSONObject object, String key) throws IOException {
        JSONArray array = object.optJSONArray(key);
        if (array == null && object.has(key)) {
            throw new IOException("Expected a JSON array for " + key);
        }
        return array;
    }

    private static String requiredString(JSONObject object, String key) throws IOException {
        Object value = object.opt(key);
        if (!(value instanceof String)) {
            throw new IOException("Expected a string for " + key);
        }
        return (String) value;
    }

    private BackupEnvelope.SettingsEntry decodeSettingsEntry(JSONObject item, int index) throws IOException {
        String store = requiredString(item, KEY_STORE);
        if (!STORE_SIMULATION.equals(store) && !STORE_DEFAULT.equals(store)) {
            throw new IOException("Unknown settings store at " + index + ": " + store);
        }
        String key = requiredString(item, KEY_KEY);
        if (key.trim().isEmpty() || key.codePoints().anyMatch(Character::isISOControl)) {
            throw new IOException("Invalid settings key at " + index);
        }
        String type = requiredString(item, KEY_TYPE);
        Object value = decodeTypedValue(type, item.opt(KEY_VALUE), index);
        return new BackupEnvelope.SettingsEntry(store, key, type, value);
    }

    static Object decodeTypedValue(String type, Object raw, int index) throws IOException {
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
                long value = exactLong(raw, index);
                if (value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) {
                    return (int) value;
                }
                break;
            case "long":
                return exactLong(raw, index);
            case "float":
                if (raw instanceof Number) {
                    float floatValue = ((Number) raw).floatValue();
                    if (Float.isFinite(floatValue)) {
                        return floatValue;
                    }
                }
                break;
            default:
                throw new IOException("Unknown settings type at " + index + ": " + type);
        }
        throw new IOException("Value does not match declared type " + type + " at " + index);
    }

    private static long exactLong(Object raw, int index) throws IOException {
        if (raw instanceof Integer || raw instanceof Long) {
            return ((Number) raw).longValue();
        }
        if (raw instanceof Double) {
            double value = (Double) raw;
            // Long.MAX_VALUE rounds up to 2^63 as a double, so this bound is exclusive.
            if (Double.isFinite(value) && Math.rint(value) == value && value >= -0x1.0p63 && value < 0x1.0p63) {
                return (long) value;
            }
        }
        if (raw instanceof BigDecimal) {
            try {
                return ((BigDecimal) raw).longValueExact();
            } catch (ArithmeticException exception) {
                throw new IOException("Expected an integer in range at " + index, exception);
            }
        }
        throw new IOException("Expected an integer in range at " + index);
    }
}
