package com.acooldog.toolbox.backup.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * In-memory model of a backup envelope. Route content is an opaque raw JSON string:
 * nothing here parses, rebuilds or reorders the internal route structure, so an
 * export/import round-trip is byte-identical for each route file.
 */
public final class BackupEnvelope {
    public static final int CURRENT_VERSION = 1;

    public final int version;
    public final long exportedAt;
    public final List<SettingsEntry> settings;
    public final List<RouteEntry> routes;

    public BackupEnvelope(int version, long exportedAt, List<SettingsEntry> settings, List<RouteEntry> routes) {
        this.version = version;
        this.exportedAt = exportedAt;
        this.settings = Collections.unmodifiableList(new ArrayList<>(settings));
        this.routes = Collections.unmodifiableList(new ArrayList<>(routes));
    }

    public static final class SettingsEntry {
        public final String store;
        public final String key;
        public final String type;
        public final Object value;

        public SettingsEntry(String store, String key, String type, Object value) {
            this.store = store;
            this.key = key;
            this.type = type;
            this.value = value;
        }
    }

    public static final class RouteEntry {
        public final String id;
        public final String content;

        public RouteEntry(String id, String content) {
            this.id = id;
            this.content = content;
        }
    }
}
