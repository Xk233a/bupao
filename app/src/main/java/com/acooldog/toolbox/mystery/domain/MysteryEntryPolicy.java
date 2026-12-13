package com.acooldog.toolbox.mystery.domain;

public enum MysteryEntryPolicy {
    NEAREST_POINT("nearest_point"),
    ROUTE_START("route_start");

    private final String prefValue;

    MysteryEntryPolicy(String prefValue) {
        this.prefValue = prefValue;
    }

    public String getPrefValue() {
        return prefValue;
    }

    public static MysteryEntryPolicy fromPrefValue(String value) {
        for (MysteryEntryPolicy policy : values()) {
            if (policy.prefValue.equals(value)) {
                return policy;
            }
        }
        return NEAREST_POINT;
    }
}
