package com.acooldog.toolbox.mystery.runtime;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;

import com.acooldog.toolbox.R;
import com.acooldog.toolbox.config.SimulationPrefsStore;
import com.acooldog.toolbox.mystery.domain.CheckpointCardSnapshot;
import com.acooldog.toolbox.mystery.domain.CheckpointTextParser;
import com.acooldog.toolbox.mystery.domain.MysteryAutoSwitchStateMachine;
import com.acooldog.toolbox.mystery.domain.MysteryFeatureConfig;
import com.acooldog.toolbox.mystery.domain.MysteryRouteSwitchAction;
import com.acooldog.toolbox.mystery.domain.OcrTextElement;
import com.acooldog.toolbox.mystery.service.MysteryMonitorBridge;
import com.acooldog.toolbox.mystery.service.MysteryScreenMonitorService;
import com.acooldog.toolbox.mystery.ui.MysteryPrefsBridge;
import com.acooldog.toolbox.route.domain.model.RouteDefinition;
import com.acooldog.toolbox.route.domain.service.RouteSimulationEngine;
import com.elvishew.xlog.XLog;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** 主线程持有，负责授权、监控会话和自动切线的生命周期。 */
public final class MysteryRuntimeController implements MysteryMonitorBridge.Listener {
    public interface Host {
        List<RouteDefinition> getRoutes();

        RouteDefinition getSelectedRoute();

        boolean isSimulating();

        boolean switchRoute(RouteDefinition route, RouteSimulationEngine.EntryPolicy policy);

        void requestProjectionPermission(Intent intent);

        void showToast(String message);
    }

    private final Context context;
    private final SimulationPrefsStore prefsStore;
    private final Host host;
    private final MysteryMonitorBridge bridge = MysteryMonitorBridge.getInstance();
    private final MysteryAutoSwitchStateMachine stateMachine;
    private MysteryFeatureConfig config;
    private CheckpointTextParser parser;
    private boolean permissionPending;
    private boolean permissionCancelled;
    private boolean destroyed;
    private boolean suppressManualChange;
    private String pendingAutomaticRouteId;
    private String initialRouteId;
    private String observedRouteId;
    private String lastOcrLog;
    private long sessionId;

    public MysteryRuntimeController(Context context, SimulationPrefsStore prefsStore, Host host) {
        this.context = context.getApplicationContext();
        this.prefsStore = prefsStore;
        this.host = host;
        config = MysteryPrefsBridge.load(prefsStore);
        parser = new CheckpointTextParser(config);
        RouteDefinition selected = host.getSelectedRoute();
        initialRouteId = selected == null ? null : selected.getId();
        observedRouteId = initialRouteId;
        stateMachine = new MysteryAutoSwitchStateMachine(initialRouteId, config);
    }

    public void reloadConfig() {
        onConfigUpdated(MysteryPrefsBridge.load(prefsStore));
    }

    public void onSimulationStarting(RouteDefinition initialRoute) {
        if (destroyed) {
            return;
        }
        config = MysteryPrefsBridge.load(prefsStore);
        parser = new CheckpointTextParser(config);
        stateMachine.updateConfig(config);
        initialRouteId = initialRoute == null ? null : initialRoute.getId();
        observedRouteId = initialRouteId;
        pendingAutomaticRouteId = null;
        stateMachine.reset(initialRouteId);
        lastOcrLog = null;
        XLog.i("[Mystery] 模拟启动 initialRoute=" + initialRouteId + " running=" + host.isSimulating()
                + " enabled=" + config.isEnabled() + " mappings=" + config.getMappings());
        ensureMonitoring();
    }

    public void onProjectionPermissionResult(int resultCode, Intent data) {
        if (!permissionPending) {
            return;
        }
        permissionPending = false;
        XLog.i("[Mystery] 收到录屏授权结果 resultCode=" + resultCode + " cancelled=" + permissionCancelled
                + " running=" + host.isSimulating());
        if (destroyed || !host.isSimulating() || !config.isActiveAndConfigured()) {
            return;
        }
        if (permissionCancelled) {
            ensureMonitoring();
            return;
        }
        if (resultCode != Activity.RESULT_OK || data == null) {
            noteSession("录屏授权未通过");
            host.showToast(context.getString(R.string.route_mystery_projection_denied));
            return;
        }
        bridge.registerListener(this);
        sessionId = bridge.beginSession();
        Intent serviceIntent = new Intent(context, MysteryScreenMonitorService.class)
                .putExtra(MysteryScreenMonitorService.EXTRA_RESULT_CODE, resultCode)
                .putExtra(MysteryScreenMonitorService.EXTRA_RESULT_DATA, data)
                .putExtra(MysteryScreenMonitorService.EXTRA_SESSION_ID, sessionId);
        try {
            context.startForegroundService(serviceIntent);
        } catch (RuntimeException exception) {
            XLog.w("[Mystery] 无法启动录屏前台服务", exception);
            stopMonitoring("无法启动录屏前台服务：" + exception.getClass().getSimpleName(), true);
            host.showToast(context.getString(R.string.route_mystery_projection_stopped));
        }
    }

    @Override
    public void onOcrElements(List<OcrTextElement> elements) {
        if (destroyed) {
            return;
        }
        CheckpointCardSnapshot snapshot = parser.parse(elements);
        if (!host.isSimulating()) {
            reportDecision(snapshot, "模拟已暂停或结束", null);
            stopMonitoring("模拟已暂停或结束", false);
            return;
        }
        MysteryRouteSwitchAction action = stateMachine.onSnapshot(snapshot);
        String decision = stateMachine.getLastDecision();
        if (action.getType() == MysteryRouteSwitchAction.Type.NONE) {
            reportDecision(snapshot, decision, null);
            return;
        }
        RouteDefinition target = findRoute(action.getTargetRouteId());
        if (target == null || target.getPoints().size() < 2) {
            // 领域层只生成决策，实际执行失败时让后续有效卡片重新确认。
            stateMachine.reset(initialRouteId);
            reportDecision(snapshot, decision + "，目标路线缺失或不足两个点：" + action.getTargetRouteId(), null);
            return;
        }
        pendingAutomaticRouteId = target.getId();
        suppressManualChange = true;
        try {
            if (!host.switchRoute(target, MysteryPrefsBridge.toEnginePolicy(action.getEntryPolicy()))) {
                pendingAutomaticRouteId = null;
                stateMachine.reset(initialRouteId);
                reportDecision(snapshot, decision + "，模拟引擎未接受切线", null);
                return;
            }
        } catch (IllegalArgumentException exception) {
            pendingAutomaticRouteId = null;
            stateMachine.reset(initialRouteId);
            XLog.w("[Mystery] 切线参数无效 target=" + target.getId(), exception);
            reportDecision(snapshot, decision + "，切线参数无效", null);
            return;
        } finally {
            suppressManualChange = false;
        }
        int message = action.getType() == MysteryRouteSwitchAction.Type.SWITCH_TO_CHECKPOINT
                ? R.string.route_mystery_switched_to_checkpoint : R.string.route_mystery_returned_initial;
        String operation = action.getType() == MysteryRouteSwitchAction.Type.SWITCH_TO_CHECKPOINT ? "切线" : "回切";
        reportDecision(snapshot, decision, "已向引擎提交" + operation + "至「" + target.getName()
                + "」 [" + action.getType() + ", " + target.getId() + ", " + action.getEntryPolicy() + "]");
        host.showToast(context.getString(message, action.getCheckpointName(), target.getName()));
    }

    @Override
    public void onCaptureInterrupted() {
        // 不让录屏中断前的候选帧参与恢复后的确认，保留弹窗中的最近一次 OCR 结果。
        stateMachine.onSnapshot(new CheckpointCardSnapshot(false, false,
                Collections.emptyList(), Collections.emptyList()));
        lastOcrLog = null;
    }

    private void reportDecision(CheckpointCardSnapshot snapshot, String decision, String action) {
        bridge.recordDecision(sessionId, snapshot, decision, action);
        String log = "recognized=" + snapshot.isRecognizedRunCard() + " pending=" + snapshot.hasPendingAllocation()
                + " active=" + snapshot.getActiveCheckpoints() + " completed=" + snapshot.getCompletedCheckpoints()
                + " mappings=" + config.getMappings() + " decision=" + decision;
        if (action != null) {
            XLog.i("[Mystery] " + log + " action=" + action);
        } else if (!log.equals(lastOcrLog)) {
            XLog.d("[Mystery] " + log);
        }
        lastOcrLog = log;
    }

    private RouteDefinition findRoute(String routeId) {
        List<RouteDefinition> routes = host.getRoutes();
        if (routes != null) {
            for (RouteDefinition route : routes) {
                if (route.getId().equals(routeId)) {
                    return route;
                }
            }
        }
        RouteDefinition selected = host.getSelectedRoute();
        return selected != null && selected.getId().equals(routeId) ? selected : null;
    }

    /** picker 在执行选择前调用，明确撤销尚未完成的自动切线标记。 */
    public void onManualRouteChanged(String routeId) {
        if (destroyed || suppressManualChange) {
            return;
        }
        pendingAutomaticRouteId = null;
        observedRouteId = routeId;
        initialRouteId = routeId;
        stateMachine.notifyRouteManuallyChanged(routeId);
        if (sessionId != 0) {
            XLog.d("[Mystery] 更新初始路线 initialRoute=" + routeId);
        }
    }

    /** 引擎在平滑过渡结束时才发布 selectedRoute，不能把延迟通知当成手动切线。 */
    public void onSelectedRouteChanged(String routeId) {
        if (destroyed || Objects.equals(observedRouteId, routeId)) {
            return;
        }
        observedRouteId = routeId;
        if (suppressManualChange || Objects.equals(pendingAutomaticRouteId, routeId)) {
            XLog.i("[Mystery] 自动切线目标已生效 route=" + routeId);
            pendingAutomaticRouteId = null;
            return;
        }
        onManualRouteChanged(routeId);
    }

    public void onConfigUpdated(MysteryFeatureConfig newConfig) {
        if (destroyed) {
            return;
        }
        config = Objects.requireNonNull(newConfig, "newConfig");
        parser = new CheckpointTextParser(config);
        stateMachine.updateConfig(config);
        lastOcrLog = null;
        XLog.i("[Mystery] 刷新配置 enabled=" + config.isEnabled() + " entry=" + config.getEntryPolicy()
                + " mappings=" + config.getMappings());
        if (!config.isActiveAndConfigured()) {
            String reason = config.isEnabled() ? "未配置打卡点映射" : "神秘功能已关闭";
            stopMonitoring(reason, false);
            noteSession(reason);
        } else if (host.isSimulating()) {
            ensureMonitoring();
        }
    }

    private void ensureMonitoring() {
        if (destroyed || !host.isSimulating() || !config.isActiveAndConfigured()) {
            if (!destroyed && config.isEnabled()) {
                noteSession(!config.isActiveAndConfigured() ? "未配置打卡点映射" : "模拟尚未运行或已结束");
            }
            return;
        }
        if (bridge.isMonitoring()) {
            sessionId = bridge.getActiveSessionId();
            bridge.registerListener(this);
            return;
        }
        if (permissionPending) {
            return;
        }
        permissionPending = true;
        permissionCancelled = false;
        try {
            MediaProjectionManager manager = context.getSystemService(MediaProjectionManager.class);
            noteSession("等待用户授权录屏");
            host.showToast(context.getString(R.string.route_mystery_projection_prompt));
            host.requestProjectionPermission(manager.createScreenCaptureIntent());
        } catch (RuntimeException exception) {
            permissionPending = false;
            XLog.w("[Mystery] 无法打开系统录屏授权", exception);
            noteSession("无法打开系统录屏授权：" + exception.getClass().getSimpleName());
            host.showToast(context.getString(R.string.route_mystery_projection_stopped));
        }
    }

    @Override
    public void onMonitoringStopped(boolean failed) {
        sessionId = 0;
        bridge.unregisterListener(this);
        if (!destroyed && host.isSimulating() && config.isActiveAndConfigured()) {
            host.showToast(context.getString(R.string.route_mystery_projection_stopped));
        }
    }

    public void onSimulationPausedOrStopped() {
        stopMonitoring("模拟已暂停或结束", false);
    }

    public void onDestroy() {
        destroyed = true;
        stopMonitoring("路线模拟页面已销毁", false);
    }

    private void noteSession(String message) {
        bridge.noteSession(sessionId, message);
        XLog.i("[Mystery] " + message);
    }

    private void stopMonitoring(String reason, boolean failed) {
        if (sessionId == 0 && (!permissionPending || permissionCancelled)) {
            return;
        }
        permissionCancelled = true;
        bridge.unregisterListener(this);
        if (sessionId == 0) {
            noteSession(reason);
            return;
        }
        boolean currentSession = bridge.isCurrentSession(sessionId);
        bridge.endSession(sessionId, failed, reason);
        sessionId = 0;
        if (currentSession) {
            XLog.i("[Mystery] 停止监听 reason=" + reason);
            context.stopService(new Intent(context, MysteryScreenMonitorService.class));
        }
    }
}
