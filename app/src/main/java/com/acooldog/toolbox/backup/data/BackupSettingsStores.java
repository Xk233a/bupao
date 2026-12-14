package com.acooldog.toolbox.backup.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.acooldog.toolbox.backup.domain.BackupEnvelopeCodec;
import com.acooldog.toolbox.backup.domain.SettingsSnapshotStore;
import com.acooldog.toolbox.config.SimulationPrefsStore;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class BackupSettingsStores {
    public static final String KEY_WALK = "setting_walk";
    public static final String KEY_RUN = "setting_run";
    public static final String KEY_BIKE = "setting_bike";
    public static final String KEY_RANDOM_OFFSET = "setting_random_offset";
    public static final String KEY_LAT_MAX_OFFSET = "setting_lat_max_offset";
    public static final String KEY_LON_MAX_OFFSET = "setting_lon_max_offset";
    public static final String KEY_LOG_OFF = "setting_log_off";
    public static final String KEY_POS_HISTORY = "setting_pos_history";

    public static final Map<String, Class<?>> DEFAULT_STORE_KEYS;

    static {
        Map<String, Class<?>> types = new LinkedHashMap<>();
        types.put("setting_appearance_mode", String.class);
        types.put("setting_appearance_monet", Boolean.class);
        types.put(KEY_WALK, String.class);
        types.put(KEY_RUN, String.class);
        types.put(KEY_BIKE, String.class);
        types.put(KEY_RANDOM_OFFSET, Boolean.class);
        types.put(KEY_LAT_MAX_OFFSET, String.class);
        types.put(KEY_LON_MAX_OFFSET, String.class);
        types.put(KEY_LOG_OFF, Boolean.class);
        types.put(KEY_POS_HISTORY, String.class);
        DEFAULT_STORE_KEYS = Collections.unmodifiableMap(types);
    }

    private BackupSettingsStores() {
    }

    public static SettingsSnapshotStore simulation(SimulationPrefsStore store) {
        return new SettingsSnapshotStore() {
            @Override public String storeName() {
                return BackupEnvelopeCodec.STORE_SIMULATION;
            }

            @Override public Map<String, Object> readSnapshot() {
                return store.exportSnapshot();
            }

            @Override public boolean includesKey(String key) {
                return SimulationPrefsStore.isBackupKey(key);
            }

            @Override public void validateSnapshot(Map<String, Object> values) throws IOException {
                SimulationPrefsStore.validateSnapshot(values);
            }

            @Override public void applySnapshot(Map<String, Object> values) throws IOException {
                store.importSnapshot(values);
            }
        };
    }

    public static SettingsSnapshotStore defaults(Context context) {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(context);
        return new SettingsSnapshotStore() {
            @Override public String storeName() {
                return BackupEnvelopeCodec.STORE_DEFAULT;
            }

            @Override public boolean includesKey(String key) {
                return DEFAULT_STORE_KEYS.containsKey(key);
            }

            @Override public Map<String, Object> readSnapshot() {
                Map<String, Object> snapshot = new LinkedHashMap<>();
                Map<String, ?> all = preferences.getAll();
                for (String key : DEFAULT_STORE_KEYS.keySet()) {
                    if (all.containsKey(key)) {
                        snapshot.put(key, all.get(key));
                    }
                }
                if (!snapshot.containsKey("setting_appearance_mode")) snapshot.put("setting_appearance_mode", "system");
                if (!snapshot.containsKey("setting_appearance_monet")) snapshot.put("setting_appearance_monet", true);
                return snapshot;
            }

            @Override public void validateSnapshot(Map<String, Object> values) throws IOException {
                for (Map.Entry<String, Object> entry : values.entrySet()) {
                    Class<?> expected = DEFAULT_STORE_KEYS.get(entry.getKey());
                    if (expected != null && !expected.isInstance(entry.getValue())) {
                        throw new IOException("Invalid default preference type for " + entry.getKey());
                    }
                }
            }

            @Override public void importSnapshot(Map<String, Object> values) throws IOException {
                Map<String, Object> merged = new LinkedHashMap<>(values);
                for (Map.Entry<String, Object> old : readSnapshot().entrySet()) {
                    if (old.getKey().startsWith("setting_appearance_") && !merged.containsKey(old.getKey())) {
                        merged.put(old.getKey(), old.getValue());
                    }
                }
                applySnapshot(merged);
            }

            @Override public void applySnapshot(Map<String, Object> values) throws IOException {
                validateSnapshot(values);
                SharedPreferences.Editor editor = preferences.edit();
                for (String key : DEFAULT_STORE_KEYS.keySet()) {
                    Object value = values.get(key);
                    if (value instanceof String) {
                        editor.putString(key, (String) value);
                    } else if (value instanceof Boolean) {
                        editor.putBoolean(key, (Boolean) value);
                    } else {
                        editor.remove(key);
                    }
                }
                if (!editor.commit()) {
                    throw new IOException("Unable to persist settings page preferences");
                }
            }
        };
    }
}
