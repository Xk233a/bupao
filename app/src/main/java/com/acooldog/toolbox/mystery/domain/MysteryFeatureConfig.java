package com.acooldog.toolbox.mystery.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class MysteryFeatureConfig {
    private static final String MATCH_SEPARATORS = "/\\|-_·•・.,、'\"‘’“”~:;：；。—–";

    private final boolean enabled;
    private final MysteryEntryPolicy entryPolicy;
    private final List<CheckpointRouteMapping> mappings;

    public MysteryFeatureConfig() {
        this(false, MysteryEntryPolicy.NEAREST_POINT, Collections.emptyList());
    }

    public MysteryFeatureConfig(boolean enabled, MysteryEntryPolicy entryPolicy,
            List<CheckpointRouteMapping> mappings) {
        this.enabled = enabled;
        this.entryPolicy = entryPolicy == null ? MysteryEntryPolicy.NEAREST_POINT : entryPolicy;
        if (mappings == null) {
            this.mappings = Collections.emptyList();
        } else {
            List<CheckpointRouteMapping> copy = new ArrayList<>(mappings);
            copy.forEach(Objects::requireNonNull);
            this.mappings = Collections.unmodifiableList(copy);
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public MysteryEntryPolicy getEntryPolicy() {
        return entryPolicy;
    }

    public List<CheckpointRouteMapping> getMappings() {
        return mappings;
    }

    public String findRouteIdForCheckpoint(String checkpointName) {
        CheckpointRouteMapping mapping = findMappingForCheckpoint(checkpointName);
        return mapping == null ? null : mapping.getRouteId();
    }

    public CheckpointRouteMapping findMappingForCheckpoint(String checkpointName) {
        String key = normalizeForMatch(checkpointName);
        if (key.isEmpty()) {
            return null;
        }

        CheckpointRouteMapping normalizedMatch = null;
        for (CheckpointRouteMapping mapping : mappings) {
            String configuredName = mapping.getCheckpointName();
            if (configuredName.equals(checkpointName)) {
                return mapping;
            }
            if (normalizedMatch == null && key.equals(normalizeForMatch(configuredName))) {
                normalizedMatch = mapping;
            }
        }
        return normalizedMatch;
    }

    public static String normalizeForMatch(String text) {
        if (text == null) {
            return "";
        }

        StringBuilder normalized = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\uFF01' && c <= '\uFF5E') {
                c = (char) (c - 0xFEE0);
            }
            if (Character.isWhitespace(c) || Character.isSpaceChar(c) || MATCH_SEPARATORS.indexOf(c) >= 0) {
                continue;
            }
            normalized.append(Character.toLowerCase(c));
        }
        return normalized.toString();
    }

    public boolean isActiveAndConfigured() {
        return enabled && !mappings.isEmpty();
    }
}
