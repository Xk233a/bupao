package com.acooldog.toolbox.mystery.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 接收底部卡片裁剪区域的 OCR 行，保留视觉顺序及同行右侧的状态片段。 */
public final class CheckpointTextParser {
    // 显式覆盖 Unicode 空白，兼容 Android ICU 和 JVM 的正则语法。
    private static final String SPACE = "[\\s\\p{Z}\\u0085]";
    private static final Pattern WHITESPACE = Pattern.compile(SPACE + "+");
    private static final Pattern EDGE_WHITESPACE = Pattern.compile("^" + SPACE + "+|" + SPACE + "+$");
    private static final Pattern COMPLETED_SUFFIX = Pattern.compile(
            "已" + SPACE + "*打" + SPACE + "*卡" + SPACE + "*$");
    private static final Pattern LEADING_ICONS = Pattern.compile(
            "^(?:[✓✔√●○◎◉⊙〇@©®•·☑☒]" + SPACE + "*|[\\p{P}\\p{S}]" + SPACE + "+)+");
    private static final Pattern AMBIGUOUS_ICON = Pattern.compile("^[Oo0Q回]" + SPACE + "*");
    private static final Pattern METER_UNIT = Pattern.compile("\\d(?:\\.\\d+)?m");
    private static final Pattern UNBRACKETED_DISTANCE = Pattern.compile(
            "(?:距离你|距你|距您|距离目标|剩余)" + SPACE + "*\\d+(?:\\.\\d+)?"
                    + SPACE + "*(?:公里|米|km|m)?" + SPACE + "*$", Pattern.CASE_INSENSITIVE);
    private static final Set<String> BUTTONS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "开始乐跑", "长按暂停", "继续", "结束", "暂停", "继续乐跑", "结束乐跑")));

    private final MysteryFeatureConfig config;

    public CheckpointTextParser() {
        this(new MysteryFeatureConfig());
    }

    /** 配置用于识别只剩净名称、缺少状态或距离标签的卡片。 */
    public CheckpointTextParser(MysteryFeatureConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    public CheckpointCardSnapshot parse(List<OcrTextElement> elements) {
        List<VisualLine> lines = clusterLines(elements);
        boolean recognized = false;
        // 先建立整帧上下文，卡片标识也可能在名称的下方。
        for (VisualLine line : lines) {
            String text = line.text(false);
            String compact = compact(text);
            if (hasCardSignal(compact) || (!isHint(compact)
                    && config.findRouteIdForCheckpoint(cleanName(text)) != null)) {
                recognized = true;
            }
        }

        boolean pending = false;
        List<String> active = new ArrayList<>();
        List<String> completed = new ArrayList<>();
        for (VisualLine line : lines) {
            String text = line.text(false);
            String compact = compact(text);
            if (compact.isEmpty() || isHint(compact)) {
                continue;
            }
            if (compact.contains("待分配") || compact.contains("分配打卡点")) {
                pending = true;
                continue;
            }
            if (line.hasCompletedMarker()) {
                String name = cleanName(COMPLETED_SUFFIX.matcher(line.text(true)).replaceFirst(""));
                if (!name.isEmpty()) {
                    completed.add(name);
                }
                continue;
            }
            String name = cleanName(text);
            if (!name.isEmpty() && recognized) {
                active.add(name);
            }
        }
        return new CheckpointCardSnapshot(recognized, pending, active, completed);
    }

    private static List<VisualLine> clusterLines(List<OcrTextElement> elements) {
        List<OcrTextElement> sorted = new ArrayList<>(elements);
        sorted.removeIf(element -> element.getText().trim().isEmpty());
        sorted.sort(Comparator.comparingInt(OcrTextElement::centerY)
                .thenComparingInt(OcrTextElement::getLeft));
        List<VisualLine> lines = new ArrayList<>();
        for (OcrTextElement element : sorted) {
            VisualLine closest = null;
            double closestDistance = Double.MAX_VALUE;
            for (VisualLine line : lines) {
                double distance = Math.abs((double) line.anchor.centerY() - element.centerY());
                double tolerance = Math.max(12d, 0.65d * Math.min(
                        line.anchor.height(), element.height()));
                if (distance <= tolerance && distance < closestDistance) {
                    closest = line;
                    closestDistance = distance;
                }
            }
            if (closest == null) {
                lines.add(new VisualLine(element));
            } else {
                closest.elements.add(element);
            }
        }
        for (VisualLine line : lines) {
            line.elements.sort(Comparator.comparingInt(OcrTextElement::getLeft));
        }
        return lines;
    }

    private static String compact(String text) {
        return WHITESPACE.matcher(text).replaceAll("");
    }

    private static boolean hasCardSignal(String text) {
        return text.contains("定向打卡") || text.contains("待分配")
                || text.contains("分配打卡点") || text.contains("已打卡")
                || text.contains("距你") || text.contains("距离你") || text.contains("距离目标")
                || !stripDistanceSuffix(text).equals(text);
    }

    private static boolean isHint(String text) {
        return BUTTONS.contains(text) || text.startsWith("定向打卡") || text.startsWith("数据来源")
                || text.contains("当前打卡点打完卡后") || text.contains("经过时系统会自动打卡");
    }

    private String cleanName(String text) {
        String name = EDGE_WHITESPACE.matcher(stripDistanceSuffix(text)).replaceAll("");
        name = LEADING_ICONS.matcher(name).replaceFirst("");
        if (config.findRouteIdForCheckpoint(name) != null) {
            return name;
        }
        Matcher icon = AMBIGUOUS_ICON.matcher(name);
        if (icon.find() && icon.end() < name.length() && (icon.end() > 1 || isHan(name.codePointAt(1)))) {
            String candidate = name.substring(icon.end());
            if ((icon.end() > 1 && name.charAt(0) != '回') || config.findRouteIdForCheckpoint(candidate) != null) {
                return candidate;
            }
        }
        return name;
    }

    private static String stripDistanceSuffix(String text) {
        int start = Math.max(text.lastIndexOf('('), text.lastIndexOf('（'));
        start = Math.max(start, Math.max(text.lastIndexOf('['), text.lastIndexOf('【')));
        if (start >= 0) {
            String suffix = compact(text.substring(start + 1)).toLowerCase(Locale.ROOT);
            if (suffix.contains("距") || suffix.contains("米") || suffix.contains("公里") || suffix.contains("km")
                    || suffix.contains("剩余") || METER_UNIT.matcher(suffix).find()) {
                return text.substring(0, start);
            }
        }
        return UNBRACKETED_DISTANCE.matcher(text).replaceFirst("");
    }

    private static boolean isHan(int codePoint) {
        return Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN;
    }

    private static final class VisualLine {
        private final OcrTextElement anchor;
        private final List<OcrTextElement> elements = new ArrayList<>();

        private VisualLine(OcrTextElement anchor) {
            this.anchor = anchor;
            elements.add(anchor);
        }

        private boolean hasCompletedMarker() {
            for (OcrTextElement element : elements) {
                if (compact(element.getText()).equals("已打卡")) {
                    return true;
                }
            }
            return COMPLETED_SUFFIX.matcher(text(false)).find();
        }

        private String text(boolean excludeCompletedFragments) {
            StringBuilder joined = new StringBuilder();
            for (OcrTextElement element : elements) {
                String fragment = element.getText().trim();
                if (excludeCompletedFragments && compact(fragment).equals("已打卡")) {
                    continue;
                }
                if (joined.length() > 0 && !(isHan(joined.codePointBefore(joined.length()))
                        && isHan(fragment.codePointAt(0)))) {
                    joined.append(' ');
                }
                joined.append(fragment);
            }
            return joined.toString();
        }
    }
}
