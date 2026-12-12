package com.acooldog.toolbox.backup.data;

import android.content.Context;

import androidx.preference.PreferenceManager;

import com.acooldog.toolbox.backup.domain.SettingsSnapshotStore;
import com.acooldog.toolbox.config.SimulationPrefsStore;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The two settings stores participating in a backup: SimulationPrefsStore
 * (simulation parameters) and the default SharedPreferences behind the settings
 * page. Store names match BackupEnvelopeCodec constants.
 */
public final class BackupSettingsStores {
    private BackupSettingsStores() {
    }

    public static SettingsSnapshotStore simulation(SimulationPrefsStore store) {
        return new SettingsSnapshotStore() {
            @Override public String storeName() {
                return "simulation";
            }

            @Override public Map<String, Object> readSnapshot() {
                return store.exportSnapshot();
            }

            @Override public void applySnapshot(Map<String, Object> values) {
                store.importSnapshot(values);
            }
        };
    }

    public static SettingsSnapshotStore defaults(Context context) {
        return new SettingsSnapshotStore() {
            private final android.content.SharedPreferences preferences =
                    PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());

            @Override public String storeName() {
                return "default";
            }

            @Override public Map<String, Object> readSnapshot() {
                Map<String, Object> snapshot = new LinkedHashMap<>();
                Map<String, ?> all = preferences.getAll();
                for (String key : DEFAULT_STORE_KEYS) {
                    Object value = all.get(key);
                    if (value instanceof String || value instanceof Integer || value instanceof Long
                            || value instanceof Float || value instanceof Boolean) {
                        snapshot.put(key, value);
                    }
                }
                return snapshot;
            }

            @Override public void applySnapshot(Map<String, Object> values) {
                // Overwrite exactly the known settings-page keys; unrelated state in the
                // same default store (e.g. update check timestamps) stays untouched.
                android.content.SharedPreferences.Editor editor = preferences.edit();
                for (String key : DEFAULT_STORE_KEYS) {
                    if (values != null && values.containsKey(key)) {
                        Object value = values.get(key);
                        if (value instanceof String) {
                            editor.putString(key, (String) value);
                        } else if (value instanceof Boolean) {
                            editor.putBoolean(key, (Boolean) value);
                        } else if (value instanceof Integer) {
                            editor.putInt(key, (Integer) value);
                        } else if (value instanceof Long) {
                            editor.putLong(key, (Long) value);
                        } else if (value instanceof Float) {
                            editor.putFloat(key, (Float) value);
                        }
                    } else {
                        editor.remove(key);
                    }
                }
                editor.apply();
            }
        };
    }

    /**
     * Keys of the settings page (SettingsScreen.kt). Kept in one place so export
     * and import agree on the scope of the "default" store.
     */
    public static final String[] DEFAULT_STORE_KEYS = {
            "setting_walk",
            "setting_run",
            "setting_bike",
            "setting_random_offset",
            "setting_lat_max_offset",
            "setting_lon_max_offset",
            "setting_log_off",
            "setting_pos_history",
    };
}
