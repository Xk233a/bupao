package com.acooldog.toolbox.mystery.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

public class CheckpointTextParserTest {
    private static final String LIBRARY = "图书馆门口台阶处";
    private final CheckpointTextParser parser = new CheckpointTextParser();

    @Test
    public void pendingAllocationDoesNotBecomeCheckpoint() {
        CheckpointCardSnapshot snapshot = parseLines("待分配(再跑123米后分配打卡点)");

        assertTrue(snapshot.isRecognizedRunCard());
        assertTrue(snapshot.hasPendingAllocation());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
        assertTrue(snapshot.getCompletedCheckpoints().isEmpty());
    }

    @Test
    public void allocationPromptAloneRecognizesCard() {
        CheckpointCardSnapshot snapshot = parseLines("再跑50米后分配打卡点");

        assertTrue(snapshot.isRecognizedRunCard());
        assertTrue(snapshot.hasPendingAllocation());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
    }

    @Test
    public void activeCheckpointSupportsDistanceSuffixVariants() {
        for (String suffix : List.of("(距你123米)", "（距离你123米）", "(距您1.2公里)",
                "(距你1.2公里)", "(距离123m)", "(剩余123米)", "(距离目标0.3km)",
                "（ 距 离 你 123 米 ）", "(距你0.5KM)", "（1.2公里）",
                "(距你242米", "（距离你123米", "[距你242米]", "【距离你123米】",
                "(距你242米}", "(距你242米|", "[242M]",
                " 距你242米", "距离你123米", "距您 1.2 km", "剩余242")) {
            CheckpointCardSnapshot snapshot = parseLines(LIBRARY + suffix);

            assertTrue(suffix, snapshot.isRecognizedRunCard());
            assertFalse(suffix, snapshot.hasPendingAllocation());
            assertEquals(suffix, List.of(LIBRARY), snapshot.getActiveCheckpoints());
            assertTrue(suffix, snapshot.getCompletedCheckpoints().isEmpty());
        }
    }

    @Test
    public void activeCheckpointStripsLeadingIcons() {
        for (String prefix : List.of("✓", "✔ ", "√", "● ", "○", "◎ ", "◉", "© ",
                "®", "• ", "·", "! ", "★ ", "✓ ● ", "◎", "⊙", "〇", "©", "☑", "☒")) {
            CheckpointCardSnapshot snapshot = parseLines(prefix + LIBRARY + "(距你12米)");

            assertEquals(prefix, List.of(LIBRARY), snapshot.getActiveCheckpoints());
        }
    }

    @Test
    public void iconCleanupPreservesChineseEnglishAndDigitPrefixes() {
        for (String name : List.of(LIBRARY, "Library Gate", "A1集合点", "3号教学楼", "#3入口",
                "A1教学楼", "01号门", "O型广场", "C++教学楼", "1号门")) {
            assertEquals(List.of(name), parseLines(name + "(距你12米)").getActiveCheckpoints());
        }
    }

    @Test
    public void ambiguousIconsRequireExactConfiguredFallbackWhenTouchingName() {
        CheckpointTextParser configuredParser = new CheckpointTextParser(new MysteryFeatureConfig(
                true, MysteryEntryPolicy.NEAREST_POINT, Arrays.asList(
                        new CheckpointRouteMapping(LIBRARY, "library"),
                        new CheckpointRouteMapping("型广场", "square"),
                        new CheckpointRouteMapping("O型广场", "o-square"),
                        new CheckpointRouteMapping("1号门", "gate"))));

        for (String prefix : Arrays.asList("O", "o", "0", "Q", "回", "回 ", "O ", "0 ")) {
            CheckpointCardSnapshot snapshot = configuredParser.parse(Collections.singletonList(
                    block(prefix + LIBRARY, 20, 20, 24)));
            assertTrue(prefix, snapshot.isRecognizedRunCard());
            assertEquals(prefix, Collections.singletonList(LIBRARY), snapshot.getActiveCheckpoints());
        }
        for (String name : Arrays.asList("O型广场", "01号门", "O" + LIBRARY + "外")) {
            CheckpointCardSnapshot snapshot = configuredParser.parse(Collections.singletonList(
                    block(name + "(距你123米)", 20, 20, 24)));
            assertEquals(Collections.singletonList(name), snapshot.getActiveCheckpoints());
        }
        CheckpointCardSnapshot snapshot = configuredParser.parse(Arrays.asList(
                block("Q" + LIBRARY, 20, 20, 24), block("[距你123米|", 220, 20, 24),
                block("已打卡", 400, 20, 24)));
        assertEquals(Collections.singletonList(LIBRARY), snapshot.getCompletedCheckpoints());
    }

    @Test
    public void noisyCheckpointNameSupportsIconFallbackAndCompletedStatus() {
        String ocrName = "女生宿舍JAVA2/门口";
        MysteryFeatureConfig config = new MysteryFeatureConfig(true, MysteryEntryPolicy.NEAREST_POINT,
                Collections.singletonList(new CheckpointRouteMapping("女生宿舍JAVA2门口", "dorm")));
        CheckpointTextParser configuredParser = new CheckpointTextParser(config);

        for (String icon : Arrays.asList("O", "◎")) {
            CheckpointCardSnapshot active = configuredParser.parse(Collections.singletonList(
                    block(icon + ocrName + "(距你80米)", 20, 20, 24)));
            assertTrue(active.isRecognizedRunCard());
            assertEquals(Collections.singletonList(ocrName), active.getActiveCheckpoints());
            assertEquals("dorm", config.findRouteIdForCheckpoint(active.getActiveCheckpoints().get(0)));
        }

        CheckpointCardSnapshot completed = configuredParser.parse(Arrays.asList(
                block(ocrName, 20, 20, 24), block("已打卡", 400, 20, 24)));
        assertTrue(completed.isRecognizedRunCard());
        assertEquals(Collections.singletonList(ocrName), completed.getCompletedCheckpoints());
        assertTrue(completed.getActiveCheckpoints().isEmpty());
    }

    @Test
    public void preservesInternalSpacingWhenJoiningOcrFragments() {
        CheckpointTextParser configuredParser = new CheckpointTextParser(new MysteryFeatureConfig(
                true, MysteryEntryPolicy.NEAREST_POINT, Collections.singletonList(
                        new CheckpointRouteMapping("C++教学楼", "route"))));
        List<OcrTextElement> name = Arrays.asList(block("C++", 20, 20, 24), block("教学楼", 140, 20, 24));
        CheckpointCardSnapshot withoutDistance = configuredParser.parse(name);
        assertTrue(withoutDistance.isRecognizedRunCard());
        assertEquals(Collections.singletonList("C++ 教学楼"), withoutDistance.getActiveCheckpoints());

        CheckpointCardSnapshot snapshot = configuredParser.parse(Arrays.asList(name.get(0), name.get(1),
                block("(距你50米", 260, 20, 24)));
        assertEquals(Collections.singletonList("C++ 教学楼"), snapshot.getActiveCheckpoints());
    }

    @Test
    public void completedCheckpointJoinsLeftNameAndRightStatusDespiteInputOrder() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(
                block("已打卡", 400, 24, 22), block("●" + LIBRARY, 30, 20, 24)));

        assertTrue(snapshot.isRecognizedRunCard());
        assertEquals(List.of(LIBRARY), snapshot.getCompletedCheckpoints());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
    }

    @Test
    public void completedCheckpointRemovesStatusDistanceAndIcon() {
        CheckpointCardSnapshot snapshot = parseLines("✓ " + LIBRARY + "（距你0米） 已 打 卡");

        assertEquals(List.of(LIBRARY), snapshot.getCompletedCheckpoints());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
    }

    @Test
    public void cleansNamesAndStatusesWithMixedWhitespace() {
        CheckpointCardSnapshot snapshot = parseLines(
                "\u3000★\u00A0 " + LIBRARY + " \u3000（距 离\u3000你12米）\u3000",
                "✓\u3000 操场北门\u00A0 已\u3000打 卡\u00A0", "长\u3000按 暂停");

        assertTrue(snapshot.isRecognizedRunCard());
        assertEquals(List.of(LIBRARY), snapshot.getActiveCheckpoints());
        assertEquals(List.of("操场北门"), snapshot.getCompletedCheckpoints());
    }

    @Test
    public void parserPatternsDoNotUseUnsupportedUnicodeFlag() throws IllegalAccessException {
        for (Field field : CheckpointTextParser.class.getDeclaredFields()) {
            if (field.getType() == Pattern.class) {
                field.setAccessible(true);
                Pattern pattern = (Pattern) field.get(null);
                assertFalse(pattern.pattern(), pattern.pattern().contains("(?U)"));
            }
        }
    }

    @Test
    public void completedCheckpointSupportsSpacedIndependentStatus() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(
                block("√ " + LIBRARY + "(距离你0米)", 30, 20, 24),
                block("已 打 卡", 400, 25, 20)));

        assertEquals(List.of(LIBRARY), snapshot.getCompletedCheckpoints());
    }

    @Test
    public void independentCompletedStatusCanBeLeftOfName() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(
                block("已打卡", 10, 20, 24), block(LIBRARY, 140, 20, 24)));

        assertEquals(List.of(LIBRARY), snapshot.getCompletedCheckpoints());
    }

    @Test
    public void twoCompletedRowsKeepTopToBottomOrder() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(
                block("已打卡", 400, 100, 24), block("操场北门", 20, 100, 24),
                block("已打卡", 400, 20, 24), block(LIBRARY, 20, 20, 24)));

        assertEquals(List.of(LIBRARY, "操场北门"), snapshot.getCompletedCheckpoints());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
    }

    @Test
    public void activeAndCompletedRowsRemainSeparate() {
        CheckpointCardSnapshot snapshot = parseLines(
                LIBRARY + "已打卡", "操场北门(距你120米)", "东门(剩余40米)");

        assertEquals(List.of(LIBRARY), snapshot.getCompletedCheckpoints());
        assertEquals(List.of("操场北门", "东门"), snapshot.getActiveCheckpoints());
    }

    @Test
    public void sameRowRetainsNameFragmentsAndDistance() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(
                block("(距你12米)", 500, 20, 24), block("门口台阶处", 180, 23, 24),
                block("图书馆", 20, 20, 24), block("✓", 0, 21, 24)));

        assertEquals(List.of(LIBRARY), snapshot.getActiveCheckpoints());
    }

    @Test
    public void englishFragmentsKeepWordSeparator() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(
                block("Library", 20, 20, 24), block("Gate", 180, 20, 24),
                block("(距你12米)", 300, 20, 24)));

        assertEquals(List.of("Library Gate"), snapshot.getActiveCheckpoints());
    }

    @Test
    public void visualRowToleranceScalesWithTextHeight() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(
                block(LIBRARY, 20, 20, 40), block("已打卡", 400, 40, 40)));

        assertEquals(List.of(LIBRARY), snapshot.getCompletedCheckpoints());
    }

    @Test
    public void visualRowToleranceDoesNotChainAcrossSeparateRows() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(
                block(LIBRARY, 20, 0, 20), block("已打卡", 400, 12, 20),
                block("操场北门(距你12米)", 20, 25, 20)));

        assertEquals(List.of(LIBRARY), snapshot.getCompletedCheckpoints());
        assertEquals(List.of("操场北门"), snapshot.getActiveCheckpoints());
    }

    @Test
    public void hintsRecognizeCardWithoutBecomingCheckpoints() {
        CheckpointCardSnapshot snapshot = parseLines(
                "定向打卡：当前打卡点打完卡后再分配下一个，经过时系统会自动打卡",
                "开始乐跑", "长按暂停", "数据来源：高德地图", "继续", "结束");

        assertTrue(snapshot.isRecognizedRunCard());
        assertFalse(snapshot.hasPendingAllocation());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
        assertTrue(snapshot.getCompletedCheckpoints().isEmpty());
    }

    @Test
    public void plainNameCanUseCardContextBelowIt() {
        CheckpointCardSnapshot snapshot = parseLines(LIBRARY, "定向打卡");

        assertTrue(snapshot.isRecognizedRunCard());
        assertEquals(List.of(LIBRARY), snapshot.getActiveCheckpoints());
    }

    @Test
    public void configuredExactNameRecognizesCardWithoutOtherSignals() {
        CheckpointTextParser configuredParser = new CheckpointTextParser(new MysteryFeatureConfig(
                true, MysteryEntryPolicy.NEAREST_POINT,
                List.of(new CheckpointRouteMapping(" " + LIBRARY + " ", "route"))));

        CheckpointCardSnapshot snapshot = configuredParser.parse(
                List.of(block(" " + LIBRARY + " ", 20, 20, 24)));

        assertTrue(snapshot.isRecognizedRunCard());
        assertEquals(List.of(LIBRARY), snapshot.getActiveCheckpoints());
    }

    @Test
    public void configuredNameDoesNotRecognizeLongerName() {
        CheckpointTextParser configuredParser = new CheckpointTextParser(new MysteryFeatureConfig(
                true, MysteryEntryPolicy.NEAREST_POINT,
                List.of(new CheckpointRouteMapping("图书馆", "route"))));

        CheckpointCardSnapshot snapshot = configuredParser.parse(
                List.of(block(LIBRARY, 20, 20, 24)));

        assertFalse(snapshot.isRecognizedRunCard());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
    }

    @Test
    public void nonCheckpointPageIsFilteredOut() {
        CheckpointCardSnapshot snapshot = parseLines("个人中心", "我的成绩", "图书馆", "继续", "结束");

        assertFalse(snapshot.isRecognizedRunCard());
        assertFalse(snapshot.hasPendingAllocation());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
        assertTrue(snapshot.getCompletedCheckpoints().isEmpty());
    }

    @Test
    public void emptyFrameIsUnrecognized() {
        CheckpointCardSnapshot snapshot = parser.parse(List.of(block("  ", 0, 0, 20)));

        assertFalse(snapshot.isRecognizedRunCard());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
        assertTrue(snapshot.getCompletedCheckpoints().isEmpty());
        assertFalse(parser.parse(List.of()).isRecognizedRunCard());
    }

    @Test
    public void onlyStatusOrDistanceDoesNotProduceEmptyCheckpointName() {
        CheckpointCardSnapshot snapshot = parseLines("✓ 已打卡", "● (距你12米)");

        assertTrue(snapshot.isRecognizedRunCard());
        assertTrue(snapshot.getActiveCheckpoints().isEmpty());
        assertTrue(snapshot.getCompletedCheckpoints().isEmpty());
    }

    @Test
    public void removesOnlyLastDistanceParenthesis() {
        CheckpointCardSnapshot snapshot = parseLines("图书馆（南门）(距你12米)");

        assertEquals(List.of("图书馆（南门）"), snapshot.getActiveCheckpoints());
    }

    @Test
    public void normalNameParenthesisSurvivesInCardContext() {
        CheckpointCardSnapshot snapshot = parseLines("定向打卡", "图书馆（南门）");

        assertEquals(List.of("图书馆（南门）"), snapshot.getActiveCheckpoints());
    }

    @Test
    public void standaloneDistanceSignalProvidesContext() {
        for (String signal : List.of("距你", "距离你", "距离目标")) {
            CheckpointCardSnapshot snapshot = parseLines(LIBRARY, signal + "123米");

            assertTrue(snapshot.isRecognizedRunCard());
            assertEquals(LIBRARY, snapshot.getActiveCheckpoints().get(0));
        }
    }

    private CheckpointCardSnapshot parseLines(String... texts) {
        List<OcrTextElement> elements = new ArrayList<>();
        for (int index = 0; index < texts.length; index++) {
            elements.add(block(texts[index], 20, index * 60, 24));
        }
        return parser.parse(elements);
    }

    private static OcrTextElement block(String text, int left, int top, int height) {
        return new OcrTextElement(text, left, top, left + 100, top + height);
    }
}
