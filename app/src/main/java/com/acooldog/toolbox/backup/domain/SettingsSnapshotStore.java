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

    void applySnapshot(Map<String, Object> values) throws IOException;
}
