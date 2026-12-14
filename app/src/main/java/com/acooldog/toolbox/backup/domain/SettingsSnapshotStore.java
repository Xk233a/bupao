package com.acooldog.toolbox.backup.domain;

import java.io.IOException;
import java.util.Map;

/**
 * One SharedPreferences-backed settings store participating in a backup. Values are
 * typed (String / Integer / Long / Float / Boolean) so a round-trip keeps each
 * key's original type.
 */
public interface SettingsSnapshotStore {
    String storeName();

    Map<String, Object> readSnapshot() throws IOException;

    default boolean includesKey(String key) {
        return true;
    }

    default void validateSnapshot(Map<String, Object> values) throws IOException {
    }

    default void importSnapshot(Map<String, Object> values) throws IOException {
        applySnapshot(values);
    }

    void applySnapshot(Map<String, Object> values) throws IOException;
}
