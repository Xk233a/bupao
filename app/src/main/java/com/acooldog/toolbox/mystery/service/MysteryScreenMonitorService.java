package com.acooldog.toolbox.mystery.service;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import androidx.core.app.NotificationCompat;

import com.acooldog.toolbox.R;
import com.acooldog.toolbox.mystery.domain.OcrTextElement;
import com.acooldog.toolbox.mystery.service.MysteryMonitorBridge.FrameState;
import com.elvishew.xlog.XLog;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MysteryScreenMonitorService extends Service {
    public static final String EXTRA_RESULT_CODE = "mystery.result_code";
    public static final String EXTRA_RESULT_DATA = "mystery.result_data";
    public static final String EXTRA_SESSION_ID = "mystery.session_id";
    private static final String LOG_PREFIX = "[Mystery] ";
    private static final String CHANNEL_ID = "mystery_screen_monitor";
    private static final int NOTE_ID = 2207;
    private static final long SAMPLE_INTERVAL_MS = 2_500L;
    private static final long FIRST_FRAME_RETRY_MS = 250L;
    private static final int MAX_FIRST_FRAME_RETRIES = 4;
    private static final int MAX_OCR_FAILURES = 5;
    private final MysteryMonitorBridge bridge = MysteryMonitorBridge.getInstance();
    private final MysteryFrameDiffFilter diffFilter = new MysteryFrameDiffFilter();
    private final AtomicBoolean ocrInFlight = new AtomicBoolean();
    private final AtomicBoolean stopping = new AtomicBoolean();
    private HandlerThread workerThread;
    private Handler worker;
    private long sessionId;
    private boolean started;
    // 以下采集资源只由 worker 线程创建和释放。
    private TextRecognizer recognizer;
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private int captureWidth;
    private int captureHeight;
    private int densityDpi;
    private int[] latestPixels;
    private int latestWidth;
    private int latestHeight;
    private int captureGeneration;
    private List<OcrTextElement> cachedElements;
    private MysteryFrameDiffFilter.Decision lastFrameDecision;
    private boolean contentVisible = true;
    private boolean visibilityReported;
    private int firstFrameRetries;
    private int consecutiveOcrFailures;

    private final MediaProjection.Callback projectionCallback = new MediaProjection.Callback() {
        @Override
        public void onStop() {
            requestStop(false, "系统已结束录屏授权");
        }

        @Override
        public void onCapturedContentResize(int width, int height) {
            if (stopping.get() || virtualDisplay == null || width <= 0 || height <= 0) {
                return;
            }
            try {
                resizeCapture(width, height);
            } catch (RuntimeException exception) {
                fail(exception);
            }
        }

        @Override
        public void onCapturedContentVisibilityChanged(boolean isVisible) {
            if (stopping.get() || (visibilityReported && contentVisible == isVisible)) {
                return;
            }
            visibilityReported = true;
            contentVisible = isVisible;
            XLog.i(LOG_PREFIX + "录屏内容可见=" + isVisible + " session=" + sessionId);
            resetCapture();
        }
    };

    private final Runnable sampleFrame = new Runnable() {
        @Override
        public void run() {
            if (stopping.get() || !contentVisible || !bridge.isCurrentSession(sessionId)) {
                return;
            }
            try {
                if (!ocrInFlight.get()) {
                    captureLatestFrame();
                }
            } catch (RuntimeException exception) {
                fail(exception);
            }
            if (!stopping.get()) {
                long delay = SAMPLE_INTERVAL_MS;
                if ((latestPixels == null || lastFrameDecision == MysteryFrameDiffFilter.Decision.DARK)
                        && firstFrameRetries < MAX_FIRST_FRAME_RETRIES) {
                    firstFrameRetries++;
                    delay = FIRST_FRAME_RETRY_MS;
                }
                worker.postDelayed(this, delay);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        workerThread = new HandlerThread("mystery-screen-monitor");
        workerThread.start();
        worker = new Handler(workerThread.getLooper());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startMonitoringForeground();
            if (started) {
                long incomingSession = intent == null ? 0 : intent.getLongExtra(EXTRA_SESSION_ID, 0);
                if (incomingSession != sessionId) {
                    String reason = "上一录屏服务尚在退出，本次录屏未启动";
                    bridge.endSession(incomingSession, true, reason);
                    requestStop(false, reason);
                }
                return START_NOT_STICKY;
            }
            started = true;
            sessionId = intent == null ? 0 : intent.getLongExtra(EXTRA_SESSION_ID, 0);
            XLog.i(LOG_PREFIX + "录屏前台服务启动 session=" + sessionId);
            if (intent == null || !bridge.isCurrentSession(sessionId)) {
                requestStop(false, "录屏会话已失效");
                return START_NOT_STICKY;
            }
            int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
            Intent data = Build.VERSION.SDK_INT >= 33
                    ? intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent.class)
                    : intent.getParcelableExtra(EXTRA_RESULT_DATA);
            if (resultCode != Activity.RESULT_OK || data == null) {
                requestStop(true, "录屏授权结果无效");
                return START_NOT_STICKY;
            }
            worker.post(() -> initializeProjection(resultCode, data));
        } catch (RuntimeException exception) {
            // startForeground 也可能因授权已撤销而失败。
            if (intent != null) {
                sessionId = intent.getLongExtra(EXTRA_SESSION_ID, 0);
            }
            fail(exception);
        }
        return START_NOT_STICKY;
    }

    private void startMonitoringForeground() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                getString(R.string.route_mystery_notification_channel), NotificationManager.IMPORTANCE_LOW));
        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(getString(R.string.route_mystery_notification_title))
                .setContentText(getString(R.string.route_mystery_notification_text))
                .setOngoing(true)
                .setSilent(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTE_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTE_ID, notification);
        }
    }

    private void initializeProjection(int resultCode, Intent data) {
        if (stopping.get() || !bridge.isCurrentSession(sessionId)) {
            return;
        }
        try {
            MediaProjectionManager manager = getSystemService(MediaProjectionManager.class);
            projection = manager.getMediaProjection(resultCode, data);
            if (projection == null) {
                requestStop(true, "系统未返回 MediaProjection");
                return;
            }
            projection.registerCallback(projectionCallback, worker);
            recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            DisplayMetrics metrics = getResources().getDisplayMetrics();
            densityDpi = Math.max(1, metrics.densityDpi);
            Rect bounds = initialCaptureBounds(metrics);
            setCaptureSize(bounds.width(), bounds.height());
            XLog.i(LOG_PREFIX + "投影初始尺寸=" + bounds.width() + "×" + bounds.height()
                    + " 采集=" + captureWidth + "×" + captureHeight + " dpi=" + densityDpi);
            imageReader = createImageReader();
            virtualDisplay = projection.createVirtualDisplay("mystery-checkpoint-capture",
                    captureWidth, captureHeight, densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.getSurface(), null, worker);
            if (virtualDisplay == null) {
                requestStop(true, "系统未创建 VirtualDisplay");
                return;
            }
            XLog.i(LOG_PREFIX + "VirtualDisplay 创建成功 session=" + sessionId);
            bridge.captureStarted(sessionId);
            worker.post(sampleFrame);
        } catch (RuntimeException exception) {
            fail(exception);
        }
    }

    private Rect initialCaptureBounds(DisplayMetrics fallback) {
        try {
            WindowManager windowManager = getSystemService(WindowManager.class);
            if (Build.VERSION.SDK_INT >= 30) {
                Rect bounds = windowManager.getMaximumWindowMetrics().getBounds();
                if (!bounds.isEmpty()) {
                    return bounds;
                }
            } else {
                DisplayMetrics metrics = new DisplayMetrics();
                windowManager.getDefaultDisplay().getRealMetrics(metrics);
                if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                    return new Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
                }
            }
            XLog.w(LOG_PREFIX + "窗口尺寸无效，使用资源显示尺寸");
        } catch (RuntimeException exception) {
            XLog.w(LOG_PREFIX + "读取窗口尺寸失败，使用资源显示尺寸", exception);
        }
        return new Rect(0, 0, fallback.widthPixels, fallback.heightPixels);
    }

    private void setCaptureSize(int width, int height) {
        double scale = Math.min(1d, 1080d / Math.max(1, width));
        captureWidth = Math.max(2, (int) Math.round(width * scale) & ~1);
        captureHeight = Math.max(2, (int) Math.round(height * scale) & ~1);
    }

    private ImageReader createImageReader() {
        return ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 3);
    }

    private void resizeCapture(int width, int height) {
        int oldWidth = captureWidth;
        int oldHeight = captureHeight;
        setCaptureSize(width, height);
        XLog.i(LOG_PREFIX + "录屏内容尺寸=" + width + "×" + height + " VirtualDisplay="
                + captureWidth + "×" + captureHeight);
        if (oldWidth == captureWidth && oldHeight == captureHeight) {
            resetCapture();
            return;
        }
        ImageReader replacement = createImageReader();
        try {
            virtualDisplay.resize(captureWidth, captureHeight, densityDpi);
            virtualDisplay.setSurface(replacement.getSurface());
        } catch (RuntimeException exception) {
            replacement.close();
            throw exception;
        }
        imageReader.close();
        imageReader = replacement;
        resetCapture();
    }

    private void resetCapture() {
        diffFilter.reset();
        captureGeneration++;
        latestPixels = null;
        cachedElements = null;
        lastFrameDecision = null;
        firstFrameRetries = 0;
        bridge.interruptCapture(sessionId, contentVisible ? FrameState.WAITING : FrameState.HIDDEN);
        worker.removeCallbacks(sampleFrame);
        if (contentVisible) {
            worker.post(sampleFrame);
        }
    }

    private void captureLatestFrame() {
        try (Image image = imageReader.acquireLatestImage()) {
            if (image != null) {
                int width = image.getWidth();
                int height = image.getHeight();
                XLog.d(LOG_PREFIX + "采集帧=" + width + "×" + height + " session=" + sessionId);
                bridge.recordFrame(sessionId, width, height);
                if (!copyBottomPixels(image, width, height)) {
                    latestPixels = null;
                    cachedElements = null;
                    diffFilter.reset();
                    lastFrameDecision = null;
                    bridge.interruptCapture(sessionId, FrameState.INVALID);
                    XLog.w(LOG_PREFIX + "跳过裁剪范围或像素缓冲无效的帧");
                    return;
                }
            }
        }
        if (latestPixels == null) {
            return;
        }
        // Image 已归还队列，OCR 的整个异步周期只持有裁剪后的小图。
        // 静止画面可能没有新的缓冲，保留最后一次裁剪像素以执行强制刷新。
        MysteryFrameDiffFilter.Decision decision = diffFilter.evaluate(
                latestPixels, latestWidth, latestHeight, SystemClock.elapsedRealtime());
        boolean changed = decision != lastFrameDecision;
        if (changed || decision == MysteryFrameDiffFilter.Decision.RECOGNIZE) {
            XLog.d(LOG_PREFIX + "帧差分=" + decision + " 裁剪=" + latestWidth + "×" + latestHeight);
        }
        lastFrameDecision = decision;
        if (decision == MysteryFrameDiffFilter.Decision.DARK) {
            cachedElements = null;
            if (changed) {
                bridge.interruptCapture(sessionId, FrameState.DARK);
            }
            return;
        }
        if (decision == MysteryFrameDiffFilter.Decision.UNCHANGED) {
            if (changed) {
                bridge.recordFrameState(sessionId, FrameState.UNCHANGED);
            }
            List<OcrTextElement> cached = cachedElements;
            if (cached != null) {
                // 独立采样已确认画面稳定，复用识别结果供领域状态机积累确认帧。
                bridge.publishElements(sessionId, cached);
            }
            return;
        }

        bridge.recordFrameState(sessionId, FrameState.RECOGNIZING);
        recognize(Bitmap.createBitmap(latestPixels, latestWidth, latestHeight, Bitmap.Config.ARGB_8888));
    }

    private boolean copyBottomPixels(Image image, int width, int height) {
        Image.Plane[] planes = image.getPlanes();
        if (width <= 0 || height <= 0 || planes.length == 0) {
            return false;
        }
        int top = Math.max(0, Math.min(height - 1, (int) (height * 0.62d)));
        int bottom = Math.max(top + 1, Math.min(height, (int) (height * 0.96d)));
        Image.Plane plane = planes[0];
        ByteBuffer buffer = plane.getBuffer();
        int base = buffer.position();
        int rowStride = plane.getRowStride();
        int pixelStride = plane.getPixelStride();
        long rowBytes = (long) (width - 1) * pixelStride + 4;
        long end = base + (long) (bottom - 1) * rowStride + rowBytes;
        long pixelCount = (long) width * (bottom - top);
        if (pixelStride < 4 || rowStride < rowBytes || end > buffer.limit()
                || pixelCount > Integer.MAX_VALUE) {
            return false;
        }
        if (latestPixels == null || latestPixels.length != pixelCount) {
            latestPixels = new int[(int) pixelCount];
        }
        latestWidth = width;
        latestHeight = bottom - top;
        for (int y = 0; y < latestHeight; y++) {
            int rowOffset = base + (top + y) * rowStride;
            for (int x = 0; x < width; x++) {
                int offset = rowOffset + x * pixelStride;
                int red = buffer.get(offset) & 255;
                int green = buffer.get(offset + 1) & 255;
                int blue = buffer.get(offset + 2) & 255;
                latestPixels[y * width + x] = buffer.get(offset + 3) == 0
                        ? 0xff000000 : 0xff000000 | (red << 16) | (green << 8) | blue;
            }
        }
        return true;
    }

    private void recognize(Bitmap bitmap) {
        ocrInFlight.set(true);
        int generation = captureGeneration;
        try {
            recognizer.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener(command -> {
                if (!worker.post(command)) {
                    // 线程退出后的完成通知仅负责释放 Bitmap。
                    command.run();
                }
            }, task -> {
                try {
                    if (stopping.get() || generation != captureGeneration || !bridge.isCurrentSession(sessionId)) {
                        return;
                    }
                    if (!task.isSuccessful()) {
                        onOcrFailure(task.getException());
                        return;
                    }
                    consecutiveOcrFailures = 0;
                    StringBuilder rawText = new StringBuilder();
                    List<OcrTextElement> elements = new ArrayList<>();
                    for (Text.TextBlock block : task.getResult().getTextBlocks()) {
                        for (Text.Line line : block.getLines()) {
                            if (rawText.length() > 0) {
                                rawText.append(" | ");
                            }
                            rawText.append(line.getText());
                            Rect bounds = line.getBoundingBox();
                            if (bounds != null) {
                                elements.add(new OcrTextElement(line.getText(), bounds.left, bounds.top,
                                        bounds.right, bounds.bottom));
                            }
                        }
                    }
                    String text = rawText.toString();
                    XLog.d(LOG_PREFIX + "OCR 原文=" + text);
                    bridge.recordOcr(sessionId, text);
                    cachedElements = elements;
                    bridge.publishElements(sessionId, elements);
                } finally {
                    bitmap.recycle();
                    ocrInFlight.set(false);
                }
            });
        } catch (RuntimeException exception) {
            bitmap.recycle();
            ocrInFlight.set(false);
            onOcrFailure(exception);
        }
    }

    private void onOcrFailure(Exception exception) {
        consecutiveOcrFailures++;
        String reason = "OCR 连续失败（" + consecutiveOcrFailures + "/" + MAX_OCR_FAILURES + "）";
        XLog.w(LOG_PREFIX + reason, exception);
        cachedElements = null;
        diffFilter.reset();
        bridge.interruptCapture(sessionId, FrameState.OCR_FAILED);
        if (consecutiveOcrFailures >= MAX_OCR_FAILURES) {
            requestStop(true, reason);
        }
    }

    private void fail(Exception exception) {
        String reason = "录屏失败：" + exception.getClass().getSimpleName();
        XLog.w(LOG_PREFIX + reason, exception);
        requestStop(true, reason);
    }

    private void requestStop(boolean failed, String reason) {
        if (stopping.compareAndSet(false, true)) {
            XLog.i(LOG_PREFIX + "录屏服务停止 session=" + sessionId + " reason=" + reason);
            bridge.endSession(sessionId, failed, reason);
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        stopping.set(true);
        bridge.endSession(sessionId, false, "录屏服务已退出");
        worker.removeCallbacks(sampleFrame);
        stopForeground(STOP_FOREGROUND_REMOVE);
        worker.post(() -> {
            try {
                releaseResources();
            } finally {
                workerThread.quitSafely();
            }
        });
        super.onDestroy();
    }

    private void releaseResources() {
        try {
            if (recognizer != null) {
                recognizer.close();
                recognizer = null;
            }
        } finally {
            try {
                if (virtualDisplay != null) {
                    virtualDisplay.release();
                    virtualDisplay = null;
                }
            } finally {
                try {
                    if (imageReader != null) {
                        imageReader.close();
                        imageReader = null;
                    }
                } finally {
                    if (projection != null) {
                        projection.unregisterCallback(projectionCallback);
                        projection.stop();
                        projection = null;
                    }
                    cachedElements = null;
                    latestPixels = null;
                }
            }
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
