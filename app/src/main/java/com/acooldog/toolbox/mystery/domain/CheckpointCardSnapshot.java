package com.acooldog.toolbox.mystery.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class CheckpointCardSnapshot {
    private final boolean recognizedRunCard;
    private final boolean hasPendingAllocation;
    private final List<String> activeCheckpoints;
    private final List<String> completedCheckpoints;

    public CheckpointCardSnapshot(boolean recognizedRunCard, boolean hasPendingAllocation,
            List<String> activeCheckpoints, List<String> completedCheckpoints) {
        this.recognizedRunCard = recognizedRunCard;
        this.hasPendingAllocation = hasPendingAllocation;
        this.activeCheckpoints = copyCheckpoints(activeCheckpoints);
        this.completedCheckpoints = copyCheckpoints(completedCheckpoints);
    }

    private static List<String> copyCheckpoints(List<String> checkpoints) {
        List<String> copy = new ArrayList<>(checkpoints);
        copy.forEach(Objects::requireNonNull);
        return Collections.unmodifiableList(copy);
    }

    public boolean isRecognizedRunCard() {
        return recognizedRunCard;
    }

    public boolean hasPendingAllocation() {
        return hasPendingAllocation;
    }

    public List<String> getActiveCheckpoints() {
        return activeCheckpoints;
    }

    public List<String> getCompletedCheckpoints() {
        return completedCheckpoints;
    }
}
