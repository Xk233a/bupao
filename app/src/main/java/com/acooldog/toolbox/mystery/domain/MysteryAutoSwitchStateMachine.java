package com.acooldog.toolbox.mystery.domain;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 只生成切线决策，调用方负责执行实际路线切换。 */
public final class MysteryAutoSwitchStateMachine {
    private String initialRouteId;
    private MysteryFeatureConfig config;
    private final int requiredStableFrames;
    private String activeCheckpointName;
    private String activeTargetRouteId;
    private final Map<String, String> handledCompletedCheckpoints = new HashMap<>();
    private MysteryRouteSwitchAction pendingAction;
    private int pendingFrames;
    private String lastDecision;

    public MysteryAutoSwitchStateMachine(String initialRouteId, MysteryFeatureConfig config) {
        this(initialRouteId, config, 2);
    }

    public MysteryAutoSwitchStateMachine(String initialRouteId, MysteryFeatureConfig config,
            int requiredStableFrames) {
        if (requiredStableFrames < 1) {
            throw new IllegalArgumentException("requiredStableFrames must be positive");
        }
        this.config = Objects.requireNonNull(config, "config");
        this.requiredStableFrames = requiredStableFrames;
        this.initialRouteId = normalizeRouteId(initialRouteId);
    }

    public synchronized MysteryRouteSwitchAction onSnapshot(CheckpointCardSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        if (!config.isActiveAndConfigured()) {
            clearPending();
            return skip("神秘功能未启用或未配置打卡点映射");
        }
        if (!snapshot.isRecognizedRunCard()) {
            clearPending();
            return skip("未识别到定向打卡卡片");
        }

        String activeKey = MysteryFeatureConfig.normalizeForMatch(activeCheckpointName);
        Set<String> completedKeys = new HashSet<>();
        for (String checkpoint : snapshot.getCompletedCheckpoints()) {
            String key = MysteryFeatureConfig.normalizeForMatch(checkpoint);
            if (!key.isEmpty()) {
                completedKeys.add(key);
            }
        }
        MysteryRouteSwitchAction candidate = null;
        boolean matchedCompletedCheckpoint = false;
        for (String checkpoint : snapshot.getActiveCheckpoints()) {
            CheckpointRouteMapping mapping = config.findMappingForCheckpoint(checkpoint);
            if (mapping == null) {
                continue;
            }
            String name = mapping.getCheckpointName();
            String key = MysteryFeatureConfig.normalizeForMatch(name);
            if (completedKeys.contains(key) || handledCompletedCheckpoints.containsKey(key)) {
                matchedCompletedCheckpoint = true;
                continue;
            }
            if (key.equals(activeKey)) {
                clearPending();
                return skip("已处理当前打卡点「" + activeCheckpointName + "」，等待完成");
            }
            candidate = new MysteryRouteSwitchAction(
                    MysteryRouteSwitchAction.Type.SWITCH_TO_CHECKPOINT, mapping.getRouteId(), name,
                    config.getEntryPolicy(), "Assigned checkpoint matched a configured route");
            break;
        }

        boolean activeCompleted = activeCheckpointName != null
                && (completedKeys.contains(activeKey) || snapshot.hasPendingAllocation());
        if (candidate == null && activeCompleted && initialRouteId != null) {
            candidate = new MysteryRouteSwitchAction(
                    MysteryRouteSwitchAction.Type.RETURN_TO_INITIAL, initialRouteId,
                    activeCheckpointName, config.getEntryPolicy(), "Active checkpoint completed");
        }
        if (candidate == null) {
            clearPending();
            if (activeCompleted) {
                return skip("当前打卡点已完成，缺少初始路线");
            }
            if (snapshot.hasPendingAllocation()) {
                return skip("等待分配打卡点");
            }
            if (matchedCompletedCheckpoint) {
                return skip("精确命中的打卡点已完成");
            }
            return skip(snapshot.getActiveCheckpoints().isEmpty() ? "未识别到待打卡点"
                    : "待打卡点未精确命中映射");
        }
        if (!confirm(candidate)) {
            return skip("「" + candidate.getCheckpointName() + "」等待稳定确认（"
                    + pendingFrames + "/" + requiredStableFrames + "）");
        }

        if (activeCompleted) {
            handledCompletedCheckpoints.put(activeKey, activeCheckpointName);
        }
        if (candidate.getType() == MysteryRouteSwitchAction.Type.SWITCH_TO_CHECKPOINT) {
            activeCheckpointName = candidate.getCheckpointName();
            activeTargetRouteId = candidate.getTargetRouteId();
            lastDecision = "精确命中打卡点「" + activeCheckpointName + "」";
            return candidate;
        }

        boolean alreadyOnInitial = initialRouteId.equals(activeTargetRouteId);
        activeCheckpointName = null;
        activeTargetRouteId = null;
        if (alreadyOnInitial) {
            return skip("当前打卡点已完成，目标即初始路线");
        }
        lastDecision = "当前打卡点已完成，准备回切初始路线";
        return candidate;
    }

    public synchronized String getLastDecision() {
        return lastDecision;
    }

    private MysteryRouteSwitchAction skip(String reason) {
        lastDecision = reason;
        return MysteryRouteSwitchAction.none();
    }

    /** 配置变更后重新积累确认帧，已执行的切线状态继续参与完成判断。 */
    public synchronized void updateConfig(MysteryFeatureConfig config) {
        this.config = Objects.requireNonNull(config, "config");
        clearPending();
    }

    /** 手动选择的路线成为新的回切基线，并开始一轮新的识别。 */
    public synchronized void notifyRouteManuallyChanged(String currentRouteId) {
        reset(currentRouteId);
    }

    public synchronized void reset(String initialRouteId) {
        this.initialRouteId = normalizeRouteId(initialRouteId);
        activeCheckpointName = null;
        activeTargetRouteId = null;
        handledCompletedCheckpoints.clear();
        clearPending();
    }

    public synchronized String getActiveCheckpointName() {
        return activeCheckpointName;
    }

    public synchronized String getActiveTargetRouteId() {
        return activeTargetRouteId;
    }

    public synchronized Set<String> getHandledCompletedCheckpoints() {
        return Collections.unmodifiableSet(new HashSet<>(handledCompletedCheckpoints.values()));
    }

    private boolean confirm(MysteryRouteSwitchAction candidate) {
        if (pendingAction == null || pendingAction.getType() != candidate.getType()
                || !Objects.equals(pendingAction.getTargetRouteId(), candidate.getTargetRouteId())
                || !Objects.equals(pendingAction.getCheckpointName(), candidate.getCheckpointName())
                || pendingAction.getEntryPolicy() != candidate.getEntryPolicy()) {
            pendingAction = candidate;
            pendingFrames = 1;
        } else {
            pendingFrames++;
        }
        if (pendingFrames < requiredStableFrames) {
            return false;
        }
        clearPending();
        return true;
    }

    private void clearPending() {
        pendingAction = null;
        pendingFrames = 0;
    }

    private static String normalizeRouteId(String routeId) {
        if (routeId == null || routeId.trim().isEmpty()) {
            return null;
        }
        return routeId.trim();
    }
}
