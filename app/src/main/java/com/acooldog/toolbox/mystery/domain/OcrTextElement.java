package com.acooldog.toolbox.mystery.domain;

import java.util.Objects;

/** OCR 文本块及其在同一张裁剪图像中的边界。 */
public final class OcrTextElement {
    private final String text;
    private final int left;
    private final int top;
    private final int right;
    private final int bottom;

    public OcrTextElement(String text, int left, int top, int right, int bottom) {
        this.text = Objects.requireNonNull(text, "text");
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    public String getText() {
        return text;
    }

    public int getLeft() {
        return left;
    }

    public int getTop() {
        return top;
    }

    public int getRight() {
        return right;
    }

    public int getBottom() {
        return bottom;
    }

    public int centerY() {
        return (int) (((long) top + bottom) / 2);
    }

    public int height() {
        return Math.max(0, bottom - top);
    }
}
