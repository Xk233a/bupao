package com.acooldog.toolbox.mystery.service;

import android.os.Handler;
import android.os.Looper;

import com.acooldog.toolbox.mystery.domain.CheckpointCardSnapshot;
import com.acooldog.toolbox.mystery.domain.OcrTextElement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** 单进程会话桥，过期会话和注销后的排队回调均不能触达 UI。 */
public final class MysteryMonitorBridge {
    public interface Listener {
        void onOcrElements(List<OcrTextElement> elements);

        void onCaptureInterrupted();

        void onMonitoringStopped(boolean failed);
    }

    public enum FrameState {
        WAITING("等待帧"), HIDDEN("录屏内容不可见"), DARK("暗屏"), UNCHANGED("静止"),
        RECOGNIZING("正在识别"), RECOGNIZED("已识别"), OCR_FAILED("识别失败"), INVALID("帧数据无效");

        public final String label;

        FrameState(String label) {
            this.label = label;
        }
    }

    public static final class DiagnosticStatus {
        public final boolean running;
        public final int width;
        public final int height;
        public final FrameState frameState;
        public final String ocrPreview;
        public final CheckpointCardSnapshot checkpoints;
        public final String sessionMessage;
        public final String decision;
        public final String lastAction;
        public final long updatedAtMillis;

        private DiagnosticStatus(MysteryMonitorBridge bridge) {
            running = bridge.captureRunning;
            width = bridge.width;
            height = bridge.height;
            frameState = bridge.frameState;
            ocrPreview = bridge.ocrPreview;
            checkpoints = bridge.checkpoints;
            sessionMessage = bridge.sessionMessage;
            decision = bridge.decision;
            lastAction = bridge.lastAction;
            updatedAtMillis = bridge.updatedAtMillis;
        }
    }

    private static final MysteryMonitorBridge INSTANCE = new MysteryMonitorBridge();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Listener listener;
    private long sessionId;
    private boolean monitoring;
    private long captureRevision;
    private boolean captureRunning;
    private int width;
    private int height;
    private FrameState frameState = FrameState.WAITING;
    private String ocrPreview = "";
    private CheckpointCardSnapshot checkpoints;
    private String sessionMessage = "尚未开始监控";
    private String decision = "";
    private String lastAction = "";
    private long updatedAtMillis;

    private MysteryMonitorBridge() {
    }

    public static MysteryMonitorBridge getInstance() {
        return INSTANCE;
    }

    public synchronized void registerListener(Listener listener) {
        this.listener = listener;
    }

    public synchronized void unregisterListener(Listener listener) {
        if (this.listener == listener) {
            this.listener = null;
        }
    }

    public synchronized long beginSession() {
        monitoring = true;
        captureRunning = false;
        width = 0;
        height = 0;
        frameState = FrameState.WAITING;
        ocrPreview = "";
        checkpoints = null;
        sessionMessage = "录屏服务正在启动";
        decision = "";
        lastAction = "";
        touchDiagnostics();
        return ++sessionId;
    }

    public synchronized boolean isMonitoring() {
        return monitoring;
    }

    public synchronized long getActiveSessionId() {
        return monitoring ? sessionId : 0;
    }

    public synchronized boolean isCurrentSession(long id) {
        return monitoring && sessionId == id;
    }

    public synchronized DiagnosticStatus getDiagnosticStatus() {
        return new DiagnosticStatus(this);
    }

    public synchronized void noteSession(long id, String message) {
        if (isCurrentSession(id) || (id == 0 && !monitoring)) {
            sessionMessage = message;
            touchDiagnostics();
        }
    }

    public synchronized void captureStarted(long id) {
        if (isCurrentSession(id)) {
            captureRunning = true;
            sessionMessage = "录屏服务运行中";
            touchDiagnostics();
        }
    }

    public synchronized void recordFrame(long id, int width, int height) {
        if (isCurrentSession(id)) {
            this.width = width;
            this.height = height;
            touchDiagnostics();
        }
    }

    public synchronized void recordFrameState(long id, FrameState state) {
        if (isCurrentSession(id)) {
            frameState = state;
            touchDiagnostics();
        }
    }

    public synchronized void recordOcr(long id, String text) {
        if (isCurrentSession(id)) {
            frameState = FrameState.RECOGNIZED;
            int end = Math.min(240, text.length());
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            ocrPreview = end < text.length() ? text.substring(0, end) + "…" : text;
            touchDiagnostics();
        }
    }

    public synchronized void recordDecision(long id, CheckpointCardSnapshot snapshot,
            String decision, String action) {
        if (isCurrentSession(id)) {
            checkpoints = snapshot;
            this.decision = decision;
            if (action != null) {
                lastAction = action;
            }
            touchDiagnostics();
        }
    }

    public synchronized void interruptCapture(long id, FrameState state) {
        if (isCurrentSession(id)) {
            recordFrameState(id, state);
            captureRevision++;
            postCaptureEvent(id, Listener::onCaptureInterrupted);
        }
    }

    public synchronized void publishElements(long id, List<OcrTextElement> elements) {
        if (!isCurrentSession(id) || listener == null) {
            return;
        }
        List<OcrTextElement> snapshot = Collections.unmodifiableList(new ArrayList<>(elements));
        postCaptureEvent(id, recipient -> recipient.onOcrElements(snapshot));
    }

    private void postCaptureEvent(long id, Consumer<Listener> event) {
        Listener recipient = listener;
        if (recipient == null) {
            return;
        }
        long revision = captureRevision;
        mainHandler.post(() -> {
            synchronized (MysteryMonitorBridge.this) {
                if (!isCurrentSession(id) || captureRevision != revision || listener != recipient) {
                    return;
                }
            }
            event.accept(recipient);
        });
    }

    public synchronized void endSession(long id, boolean failed, String message) {
        if (!isCurrentSession(id)) {
            return;
        }
        monitoring = false;
        captureRunning = false;
        sessionMessage = message;
        touchDiagnostics();
        Listener recipient = listener;
        if (recipient != null) {
            mainHandler.post(() -> {
                synchronized (MysteryMonitorBridge.this) {
                    if (sessionId != id || monitoring || listener != recipient) {
                        return;
                    }
                }
                recipient.onMonitoringStopped(failed);
            });
        }
    }

    private void touchDiagnostics() {
        updatedAtMillis = System.currentTimeMillis();
    }
}
