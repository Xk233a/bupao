package com.acooldog.toolbox.mystery.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class MysteryDomainModelsTest {
    @Test
    public void mappingTrimsAndImplementsValueEquality() {
        CheckpointRouteMapping mapping = new CheckpointRouteMapping(" 图书馆 ", " library-route ");
        CheckpointRouteMapping same = new CheckpointRouteMapping("图书馆", "library-route");

        assertEquals("图书馆", mapping.getCheckpointName());
        assertEquals("library-route", mapping.getRouteId());
        assertEquals(mapping, same);
        assertEquals(mapping.hashCode(), same.hashCode());
        assertEquals(mapping, mapping);
        assertNotEquals(mapping, new CheckpointRouteMapping("图书馆", "other-route"));
        assertNotEquals(mapping, new CheckpointRouteMapping("东门", "library-route"));
        assertNotEquals(mapping, null);
        assertNotEquals(mapping, "图书馆");
        assertTrue(mapping.toString().contains("图书馆"));
        assertTrue(mapping.toString().contains("library-route"));
    }

    @Test
    public void mappingRejectsMissingNamesAndRouteIds() {
        assertThrows(IllegalArgumentException.class, () -> new CheckpointRouteMapping(" ", "route"));
        assertThrows(IllegalArgumentException.class, () -> new CheckpointRouteMapping("点", " "));
        assertThrows(NullPointerException.class, () -> new CheckpointRouteMapping(null, "route"));
        assertThrows(NullPointerException.class, () -> new CheckpointRouteMapping("点", null));
    }

    @Test
    public void entryPolicyRoundTripsAndUnknownValuesFallBackToNearest() {
        for (MysteryEntryPolicy policy : MysteryEntryPolicy.values()) {
            assertSame(policy, MysteryEntryPolicy.fromPrefValue(policy.getPrefValue()));
        }
        assertEquals("nearest_point", MysteryEntryPolicy.NEAREST_POINT.getPrefValue());
        assertEquals("route_start", MysteryEntryPolicy.ROUTE_START.getPrefValue());
        for (String value : new String[] {null, "", "unknown", "ROUTE_START"}) {
            assertSame(MysteryEntryPolicy.NEAREST_POINT, MysteryEntryPolicy.fromPrefValue(value));
        }
    }

    @Test
    public void defaultConfigIsDisabledAndEmpty() {
        MysteryFeatureConfig config = new MysteryFeatureConfig();

        assertFalse(config.isEnabled());
        assertFalse(config.isActiveAndConfigured());
        assertSame(MysteryEntryPolicy.NEAREST_POINT, config.getEntryPolicy());
        assertTrue(config.getMappings().isEmpty());
    }

    @Test
    public void configDefensivelyCopiesMappings() {
        List<CheckpointRouteMapping> source = new ArrayList<>();
        source.add(new CheckpointRouteMapping("图书馆", "library"));
        MysteryFeatureConfig config = new MysteryFeatureConfig(true, MysteryEntryPolicy.ROUTE_START,
                source);
        source.clear();

        assertTrue(config.isEnabled());
        assertTrue(config.isActiveAndConfigured());
        assertSame(MysteryEntryPolicy.ROUTE_START, config.getEntryPolicy());
        assertEquals(1, config.getMappings().size());
        assertThrows(UnsupportedOperationException.class, () -> config.getMappings().clear());
    }

    @Test
    public void configRequiresEnabledAndAtLeastOneMapping() {
        List<CheckpointRouteMapping> mappings = List.of(new CheckpointRouteMapping("点", "route"));

        assertFalse(new MysteryFeatureConfig(false, null, mappings).isActiveAndConfigured());
        assertFalse(new MysteryFeatureConfig(true, null, List.of()).isActiveAndConfigured());
        MysteryFeatureConfig config = new MysteryFeatureConfig(true, null, null);
        assertSame(MysteryEntryPolicy.NEAREST_POINT, config.getEntryPolicy());
        assertTrue(config.getMappings().isEmpty());
    }

    @Test
    public void checkpointLookupNormalizesBothSidesAndPreservesConfiguredName() {
        CheckpointRouteMapping dorm = new CheckpointRouteMapping("女生宿舍JAVA2门口", "dorm");
        CheckpointRouteMapping gate = new CheckpointRouteMapping("Ｌｉｂｒａｒｙ・Gate", "gate");
        MysteryFeatureConfig config = new MysteryFeatureConfig(true, null, Arrays.asList(dorm, gate));

        for (String name : Arrays.asList("女生宿舍JAVA2/门口", "女生宿舍Java2 门口",
                "女生宿舍ＪＡＶＡ２·门口", " 女生宿舍\u00A0JAVA2／\u3000门口 ")) {
            assertSame(name, dorm, config.findMappingForCheckpoint(name));
            assertEquals(name, "dorm", config.findRouteIdForCheckpoint(name));
        }
        assertSame(gate, config.findMappingForCheckpoint("library gate"));
        assertEquals("女生宿舍JAVA2门口", dorm.getCheckpointName());
        assertEquals("Ｌｉｂｒａｒｙ・Gate", gate.getCheckpointName());
    }

    @Test
    public void checkpointLookupPreservesMeaningfulSymbolsAndRequiresTheWholeName() {
        MysteryFeatureConfig config = new MysteryFeatureConfig(true, null, Arrays.asList(
                new CheckpointRouteMapping("女生宿舍JAVA2门口", "dorm"),
                new CheckpointRouteMapping("C++教学楼", "teaching"),
                new CheckpointRouteMapping("1#楼（南门）", "building"),
                new CheckpointRouteMapping("图书馆门口台阶处", "library")));

        assertEquals("teaching", config.findRouteIdForCheckpoint("Ｃ＋＋ 教学楼"));
        assertEquals("building", config.findRouteIdForCheckpoint("１＃楼(南门)"));
        assertEquals("a&b", MysteryFeatureConfig.normalizeForMatch("Ａ＆Ｂ"));
        for (String name : Arrays.asList("女生宿舍JAVA1门口", "C教学楼", "1楼(南门)", "图书馆")) {
            assertNull(name, config.findMappingForCheckpoint(name));
        }
    }

    @Test
    public void noiseOnlyNamesNeverMatchEvenWithIdenticalConfiguredText() {
        String separators = "/\\|-_·•・.,、'\"‘’“”~:;：；。—–";
        MysteryFeatureConfig config = new MysteryFeatureConfig(true, null, Arrays.asList(
                new CheckpointRouteMapping(separators, "noise"),
                new CheckpointRouteMapping("图书馆", "library")));

        assertEquals("", MysteryFeatureConfig.normalizeForMatch(null));
        assertEquals("", MysteryFeatureConfig.normalizeForMatch(separators));
        assertEquals("library", config.findRouteIdForCheckpoint(" 图书馆 "));
        assertNull(config.findRouteIdForCheckpoint("图书馆门口台阶处"));
        for (String name : Arrays.asList(null, "", "\t\u00A0\u3000", separators, " ／ · — ")) {
            assertNull(config.findMappingForCheckpoint(name));
        }
    }

    @Test
    public void exactTextWinsOverEarlierNormalizedMatch() {
        CheckpointRouteMapping first = new CheckpointRouteMapping("Library Gate", "first");
        CheckpointRouteMapping exact = new CheckpointRouteMapping("library-gate", "exact");
        MysteryFeatureConfig config = new MysteryFeatureConfig(true, null, Arrays.asList(first, exact));

        assertSame(exact, config.findMappingForCheckpoint("library-gate"));
        assertSame(first, config.findMappingForCheckpoint("library/gate"));
    }

    @Test
    public void duplicateMappingsUseFirstConfiguredRoute() {
        MysteryFeatureConfig config = new MysteryFeatureConfig(true, null, List.of(
                new CheckpointRouteMapping("图书馆", "first"),
                new CheckpointRouteMapping("图书馆", "second")));

        assertEquals("first", config.findRouteIdForCheckpoint("图书馆"));
    }

    @Test
    public void snapshotDefensivelyCopiesBothLists() {
        List<String> active = new ArrayList<>(List.of("图书馆"));
        List<String> completed = new ArrayList<>(List.of("东门"));
        CheckpointCardSnapshot snapshot = new CheckpointCardSnapshot(true, true, active, completed);
        active.clear();
        completed.clear();

        assertTrue(snapshot.isRecognizedRunCard());
        assertTrue(snapshot.hasPendingAllocation());
        assertEquals(List.of("图书馆"), snapshot.getActiveCheckpoints());
        assertEquals(List.of("东门"), snapshot.getCompletedCheckpoints());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.getActiveCheckpoints().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.getCompletedCheckpoints().clear());
    }

    @Test
    public void ocrGeometryUsesImageCoordinates() {
        OcrTextElement element = new OcrTextElement("图书馆", 10, 20, 110, 50);

        assertEquals("图书馆", element.getText());
        assertEquals(10, element.getLeft());
        assertEquals(20, element.getTop());
        assertEquals(110, element.getRight());
        assertEquals(50, element.getBottom());
        assertEquals(35, element.centerY());
        assertEquals(30, element.height());
        assertEquals(0, new OcrTextElement("点", 0, 10, 10, 10).height());
    }

    @Test
    public void actionExposesDecisionAndNoneHasNoTarget() {
        MysteryRouteSwitchAction action = new MysteryRouteSwitchAction(
                MysteryRouteSwitchAction.Type.SWITCH_TO_CHECKPOINT, "route", "图书馆",
                MysteryEntryPolicy.ROUTE_START, "Assigned checkpoint");

        assertSame(MysteryRouteSwitchAction.Type.SWITCH_TO_CHECKPOINT, action.getType());
        assertEquals("route", action.getTargetRouteId());
        assertEquals("图书馆", action.getCheckpointName());
        assertSame(MysteryEntryPolicy.ROUTE_START, action.getEntryPolicy());
        assertEquals("Assigned checkpoint", action.getReason());
        assertSame(MysteryRouteSwitchAction.Type.NONE, MysteryRouteSwitchAction.none().getType());
        assertNull(MysteryRouteSwitchAction.none().getTargetRouteId());
        assertNull(MysteryRouteSwitchAction.none().getCheckpointName());
    }
}
