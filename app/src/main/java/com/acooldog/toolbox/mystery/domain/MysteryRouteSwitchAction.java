package com.acooldog.toolbox.mystery.domain;

import java.util.Objects;

public final class MysteryRouteSwitchAction {
    public enum Type {
        NONE,
        SWITCH_TO_CHECKPOINT,
        RETURN_TO_INITIAL
    }

    private static final MysteryRouteSwitchAction NONE = new MysteryRouteSwitchAction(
            Type.NONE, null, null, MysteryEntryPolicy.NEAREST_POINT, "No route change required");

    private final Type type;
    private final String targetRouteId;
    private final String checkpointName;
    private final MysteryEntryPolicy entryPolicy;
    private final String reason;

    public MysteryRouteSwitchAction(Type type, String targetRouteId, String checkpointName,
            MysteryEntryPolicy entryPolicy, String reason) {
        this.type = Objects.requireNonNull(type, "type");
        this.targetRouteId = targetRouteId;
        this.checkpointName = checkpointName;
        this.entryPolicy = Objects.requireNonNull(entryPolicy, "entryPolicy");
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public static MysteryRouteSwitchAction none() {
        return NONE;
    }

    public Type getType() {
        return type;
    }

    public String getTargetRouteId() {
        return targetRouteId;
    }

    public String getCheckpointName() {
        return checkpointName;
    }

    public MysteryEntryPolicy getEntryPolicy() {
        return entryPolicy;
    }

    public String getReason() {
        return reason;
    }
}
