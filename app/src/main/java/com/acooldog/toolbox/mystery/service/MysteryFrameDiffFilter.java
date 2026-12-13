package com.acooldog.toolbox.mystery.service;

/** 后台线程专用的纯 Java 灰度采样器，不持有原始帧。 */
public final class MysteryFrameDiffFilter {
    public enum Decision {
        DARK,
        UNCHANGED,
        RECOGNIZE
    }

    private static final int WIDTH = 64;
    private static final int HEIGHT = 16;
    private static final long FORCE_REFRESH_MS = 15_000L;
    private final int[] previous = new int[WIDTH * HEIGHT];
    private final int[] sample = new int[WIDTH * HEIGHT];
    private boolean hasPrevious;
    private long lastRecognitionAt;

    public Decision evaluate(int[] pixels, int width, int height, long nowMillis) {
        int total = 0;
        int brightest = 0;
        int absoluteDifference = 0;
        int changedPixels = 0;
        for (int y = 0; y < HEIGHT; y++) {
            int sourceY = Math.min(height - 1, (2 * y + 1) * height / (2 * HEIGHT));
            for (int x = 0; x < WIDTH; x++) {
                int sourceX = Math.min(width - 1, (2 * x + 1) * width / (2 * WIDTH));
                int pixel = pixels[sourceY * width + sourceX];
                int gray = (77 * ((pixel >>> 16) & 255) + 150 * ((pixel >>> 8) & 255)
                        + 29 * (pixel & 255)) >>> 8;
                int index = y * WIDTH + x;
                sample[index] = gray;
                total += gray;
                brightest = Math.max(brightest, gray);
                int difference = Math.abs(gray - previous[index]);
                absoluteDifference += difference;
                if (difference >= 20) {
                    changedPixels++;
                }
            }
        }
        if (total < sample.length * 8 && brightest < 24) {
            reset();
            return Decision.DARK;
        }
        if (hasPrevious && nowMillis - lastRecognitionAt < FORCE_REFRESH_MS
                && absoluteDifference < sample.length * 2 && changedPixels < 8) {
            return Decision.UNCHANGED;
        }
        System.arraycopy(sample, 0, previous, 0, sample.length);
        hasPrevious = true;
        lastRecognitionAt = nowMillis;
        return Decision.RECOGNIZE;
    }

    public void reset() {
        hasPrevious = false;
    }
}
