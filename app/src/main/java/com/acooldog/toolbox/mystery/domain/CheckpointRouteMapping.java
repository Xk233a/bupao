package com.acooldog.toolbox.mystery.domain;

import java.util.Objects;

/** 用户配置的打卡点与路线 ID，名称只做首尾空格清理。 */
public final class CheckpointRouteMapping {
    private final String checkpointName;
    private final String routeId;

    public CheckpointRouteMapping(String checkpointName, String routeId) {
        this.checkpointName = Objects.requireNonNull(checkpointName, "checkpointName").trim();
        this.routeId = Objects.requireNonNull(routeId, "routeId").trim();
        if (this.checkpointName.isEmpty() || this.routeId.isEmpty()) {
            throw new IllegalArgumentException("Checkpoint name and route ID must be nonempty");
        }
    }

    public String getCheckpointName() {
        return checkpointName;
    }

    public String getRouteId() {
        return routeId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof CheckpointRouteMapping)) {
            return false;
        }
        CheckpointRouteMapping mapping = (CheckpointRouteMapping) other;
        return checkpointName.equals(mapping.checkpointName) && routeId.equals(mapping.routeId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(checkpointName, routeId);
    }

    @Override
    public String toString() {
        return "CheckpointRouteMapping{checkpointName='" + checkpointName
                + "', routeId='" + routeId + "'}";
    }
}
