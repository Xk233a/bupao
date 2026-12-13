package com.acooldog.toolbox.mystery.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.List;
import java.util.Set;

public class MysteryAutoSwitchStateMachineTest {
    private static final String INITIAL = "initial-route";
    private static final String LIBRARY = "图书馆门口台阶处";
    private static final String LIBRARY_ROUTE = "library-route";
    private static final String GATE = "操场北门";
    private static final String GATE_ROUTE = "gate-route";

    @Test
    public void shortConfiguredNameDoesNotMatchLongerCheckpoint() {
        MysteryAutoSwitchStateMachine machine = new MysteryAutoSwitchStateMachine(INITIAL,
                config(MysteryEntryPolicy.NEAREST_POINT, new CheckpointRouteMapping("图书馆", LIBRARY_ROUTE)));

        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNull(machine.getActiveCheckpointName());
    }

    @Test
    public void fullConfiguredNameMatchesWithTrimmedWhitespace() {
        MysteryAutoSwitchStateMachine machine = new MysteryAutoSwitchStateMachine(INITIAL,
                config(MysteryEntryPolicy.NEAREST_POINT,
                        new CheckpointRouteMapping(" " + LIBRARY + " ", " " + LIBRARY_ROUTE + " ")));

        assertNone(machine.onSnapshot(active(" " + LIBRARY + " ")));
        MysteryRouteSwitchAction action = machine.onSnapshot(active(LIBRARY));

        assertSwitch(action, LIBRARY_ROUTE, LIBRARY);
        assertEquals(LIBRARY, machine.getActiveCheckpointName());
        assertEquals(LIBRARY_ROUTE, machine.getActiveTargetRouteId());
    }

    @Test
    public void singleFrameDoesNotChangeStateAndTwoConsecutiveFramesSwitch() {
        MysteryAutoSwitchStateMachine machine = machine();

        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNull(machine.getActiveCheckpointName());
        assertNull(machine.getActiveTargetRouteId());
        assertSwitch(machine.onSnapshot(active(LIBRARY)), LIBRARY_ROUTE, LIBRARY);
    }

    @Test
    public void emptyRecognizedFrameInterruptsCandidateStreak() {
        MysteryAutoSwitchStateMachine machine = machine();

        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(active()));
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertSwitch(machine.onSnapshot(active(LIBRARY)), LIBRARY_ROUTE, LIBRARY);
    }

    @Test
    public void changingCandidateRestartsStableFrameCount() {
        MysteryAutoSwitchStateMachine machine = machine();

        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(active(GATE)));
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(active(GATE)));
        assertSwitch(machine.onSnapshot(active(GATE)), GATE_ROUTE, GATE);
    }

    @Test
    public void completedCheckpointReturnsToInitialAfterTwoFrames() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);
        CheckpointCardSnapshot completed = completed(LIBRARY);

        assertNone(machine.onSnapshot(completed));
        assertEquals(LIBRARY, machine.getActiveCheckpointName());
        assertTrue(machine.getHandledCompletedCheckpoints().isEmpty());
        assertReturn(machine.onSnapshot(completed), INITIAL, LIBRARY);
        assertNull(machine.getActiveCheckpointName());
        assertNull(machine.getActiveTargetRouteId());
        assertEquals(Set.of(LIBRARY), machine.getHandledCompletedCheckpoints());
        assertNone(machine.onSnapshot(completed));
        assertNone(machine.onSnapshot(completed));
    }

    @Test
    public void ocrNameVariantsSwitchWithConfiguredNameAndReturnAfterCompletion() {
        String dorm = "女生宿舍JAVA2门口";
        String ocrName = "女生宿舍JAVA2/门口";
        String route = "dorm-route";
        MysteryAutoSwitchStateMachine machine = new MysteryAutoSwitchStateMachine(INITIAL,
                config(MysteryEntryPolicy.NEAREST_POINT, new CheckpointRouteMapping(dorm, route)));

        assertNone(machine.onSnapshot(active("女生宿舍ＪＡＶＡ２·门口")));
        assertSwitch(machine.onSnapshot(active(ocrName)), route, dorm);
        assertEquals(dorm, machine.getActiveCheckpointName());

        assertNone(machine.onSnapshot(completed("女生宿舍JAVA1门口")));
        assertNone(machine.onSnapshot(completed(ocrName)));
        assertReturn(machine.onSnapshot(completed(dorm)), INITIAL, dorm);
        assertNull(machine.getActiveCheckpointName());
        assertEquals(Collections.singleton(dorm), machine.getHandledCompletedCheckpoints());
        assertNone(machine.onSnapshot(active(ocrName)));
        assertNone(machine.onSnapshot(active(dorm)));
    }

    @Test
    public void pendingAllocationReturnsToInitialAfterTwoFrames() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);
        CheckpointTextParser parser = new CheckpointTextParser();
        CheckpointCardSnapshot pending = parser.parse(List.of(new OcrTextElement(
                "待分配(再跑123米后分配打卡点)", 0, 0, 300, 30)));

        assertNone(machine.onSnapshot(pending));
        assertReturn(machine.onSnapshot(pending), INITIAL, LIBRARY);
        assertEquals(Set.of(LIBRARY), machine.getHandledCompletedCheckpoints());
    }

    @Test
    public void mixedCompletionSignalsConfirmSameReturnCandidate() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);

        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertReturn(machine.onSnapshot(pending()), INITIAL, LIBRARY);
    }

    @Test
    public void newAssignedCheckpointTakesPriorityOverReturning() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);
        CheckpointCardSnapshot next = new CheckpointCardSnapshot(true, false,
                List.of(GATE), List.of(LIBRARY));

        assertNone(machine.onSnapshot(next));
        assertEquals(LIBRARY, machine.getActiveCheckpointName());
        assertSwitch(machine.onSnapshot(next), GATE_ROUTE, GATE);
        assertEquals(GATE, machine.getActiveCheckpointName());
        assertEquals(GATE_ROUTE, machine.getActiveTargetRouteId());
        assertEquals(Set.of(LIBRARY), machine.getHandledCompletedCheckpoints());
        assertNone(machine.onSnapshot(completed(GATE)));
        assertReturn(machine.onSnapshot(completed(GATE)), INITIAL, GATE);
        assertEquals(Set.of(LIBRARY, GATE), machine.getHandledCompletedCheckpoints());
    }

    @Test
    public void parserAndStateMachineHandleFullAssignmentCompletionCycle() {
        MysteryAutoSwitchStateMachine machine = machine();
        CheckpointTextParser parser = new CheckpointTextParser();
        CheckpointCardSnapshot assigned = parser.parse(List.of(
                new OcrTextElement("✓ " + LIBRARY + "（距离你123米）", 0, 0, 300, 30)));

        assertNone(machine.onSnapshot(assigned));
        assertSwitch(machine.onSnapshot(assigned), LIBRARY_ROUTE, LIBRARY);
        CheckpointCardSnapshot next = parser.parse(List.of(
                new OcrTextElement(LIBRARY, 0, 0, 300, 30),
                new OcrTextElement("已 打 卡", 320, 2, 420, 32),
                new OcrTextElement(GATE + "(距你80米)", 0, 70, 300, 100)));
        assertNone(machine.onSnapshot(next));
        assertSwitch(machine.onSnapshot(next), GATE_ROUTE, GATE);
        assertNone(machine.onSnapshot(pending()));
        assertReturn(machine.onSnapshot(pending()), INITIAL, GATE);
    }

    @Test
    public void multipleMatchesUseFirstUncompletedConfiguredCheckpoint() {
        MysteryAutoSwitchStateMachine machine = machine();
        CheckpointCardSnapshot snapshot = new CheckpointCardSnapshot(true, false,
                List.of("未配置点", LIBRARY, GATE), List.of(" " + LIBRARY + " "));

        assertNone(machine.onSnapshot(snapshot));
        assertSwitch(machine.onSnapshot(snapshot), GATE_ROUTE, GATE);
    }

    @Test
    public void multipleUncompletedMatchesUseFirstInVisualOrder() {
        MysteryAutoSwitchStateMachine machine = machine();

        assertNone(machine.onSnapshot(active(GATE, LIBRARY)));
        assertSwitch(machine.onSnapshot(active(GATE, LIBRARY)), GATE_ROUTE, GATE);
    }

    @Test
    public void unrecognizedPageKeepsActiveRouteAndClearsReturnCandidate() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        CheckpointCardSnapshot otherPage = new CheckpointCardSnapshot(false, true,
                List.of(GATE), List.of(LIBRARY));

        assertNone(machine.onSnapshot(otherPage));
        assertNone(machine.onSnapshot(otherPage));
        assertEquals(LIBRARY, machine.getActiveCheckpointName());
        assertEquals(LIBRARY_ROUTE, machine.getActiveTargetRouteId());
        assertTrue(machine.getHandledCompletedCheckpoints().isEmpty());
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertReturn(machine.onSnapshot(completed(LIBRARY)), INITIAL, LIBRARY);
    }

    @Test
    public void unrecognizedPageClearsOutgoingSwitchCandidate() {
        MysteryAutoSwitchStateMachine machine = machine();

        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(new CheckpointCardSnapshot(false, false, List.of(), List.of())));
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertSwitch(machine.onSnapshot(active(LIBRARY)), LIBRARY_ROUTE, LIBRARY);
    }

    @Test
    public void currentActiveCheckpointCancelsReturnCandidate() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);

        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertReturn(machine.onSnapshot(completed(LIBRARY)), INITIAL, LIBRARY);
    }

    @Test
    public void currentActiveCheckpointCancelsDifferentSwitchCandidate() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);

        assertNone(machine.onSnapshot(active(GATE)));
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(active(GATE)));
        assertSwitch(machine.onSnapshot(active(GATE)), GATE_ROUTE, GATE);
    }

    @Test
    public void missingOrUnconfiguredCheckpointDoesNotImplyCompletion() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);

        for (CheckpointCardSnapshot snapshot : List.of(active(), active("未知点"), completed("图书馆"))) {
            assertNone(machine.onSnapshot(snapshot));
            assertNone(machine.onSnapshot(snapshot));
            assertEquals(LIBRARY, machine.getActiveCheckpointName());
        }
    }

    @Test
    public void handledCompletedCheckpointCannotBeSelectedAgainFromStaleOcr() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertReturn(machine.onSnapshot(completed(LIBRARY)), INITIAL, LIBRARY);

        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNull(machine.getActiveCheckpointName());
        assertNone(machine.onSnapshot(active(LIBRARY, GATE)));
        assertSwitch(machine.onSnapshot(active(LIBRARY, GATE)), GATE_ROUTE, GATE);
    }

    @Test
    public void bothEntryPoliciesPassThroughSwitchAndReturnActions() {
        for (MysteryEntryPolicy policy : MysteryEntryPolicy.values()) {
            MysteryAutoSwitchStateMachine machine = new MysteryAutoSwitchStateMachine(INITIAL,
                    config(policy, new CheckpointRouteMapping(LIBRARY, LIBRARY_ROUTE)));

            assertNone(machine.onSnapshot(active(LIBRARY)));
            MysteryRouteSwitchAction outgoing = machine.onSnapshot(active(LIBRARY));
            assertSwitch(outgoing, LIBRARY_ROUTE, LIBRARY);
            assertSame(policy, outgoing.getEntryPolicy());
            assertNone(machine.onSnapshot(completed(LIBRARY)));
            MysteryRouteSwitchAction returning = machine.onSnapshot(completed(LIBRARY));
            assertReturn(returning, INITIAL, LIBRARY);
            assertSame(policy, returning.getEntryPolicy());
        }
    }

    @Test
    public void disabledOrEmptyConfigPreventsSwitches() {
        for (MysteryFeatureConfig config : List.of(new MysteryFeatureConfig(),
                new MysteryFeatureConfig(false, null,
                        List.of(new CheckpointRouteMapping(LIBRARY, LIBRARY_ROUTE))),
                new MysteryFeatureConfig(true, null, List.of()))) {
            MysteryAutoSwitchStateMachine machine = new MysteryAutoSwitchStateMachine(INITIAL, config);

            assertNone(machine.onSnapshot(active(LIBRARY)));
            assertNone(machine.onSnapshot(active(LIBRARY)));
            assertNull(machine.getActiveCheckpointName());
        }
    }

    @Test
    public void disablingPreservesActiveRouteAndRequiresFreshConfirmationOnReenable() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        machine.updateConfig(new MysteryFeatureConfig());

        assertNone(machine.onSnapshot(pending()));
        assertNone(machine.onSnapshot(pending()));
        assertEquals(LIBRARY, machine.getActiveCheckpointName());
        machine.updateConfig(defaultConfig());
        assertNone(machine.onSnapshot(pending()));
        assertReturn(machine.onSnapshot(pending()), INITIAL, LIBRARY);
    }

    @Test
    public void configUpdateClearsPendingAndUsesNewRouteAndEntryPolicy() {
        MysteryAutoSwitchStateMachine machine = machine();
        assertNone(machine.onSnapshot(active(LIBRARY)));
        machine.updateConfig(config(MysteryEntryPolicy.ROUTE_START,
                new CheckpointRouteMapping(LIBRARY, "updated-route")));

        assertNone(machine.onSnapshot(active(LIBRARY)));
        MysteryRouteSwitchAction action = machine.onSnapshot(active(LIBRARY));
        assertSwitch(action, "updated-route", LIBRARY);
        assertSame(MysteryEntryPolicy.ROUTE_START, action.getEntryPolicy());
    }

    @Test
    public void manualRouteChangeClearsActiveAndPendingAndUpdatesReturnBaseline() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        machine.notifyRouteManuallyChanged(" manual-route ");

        assertNull(machine.getActiveCheckpointName());
        assertNull(machine.getActiveTargetRouteId());
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        switchToLibrary(machine);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertReturn(machine.onSnapshot(completed(LIBRARY)), "manual-route", LIBRARY);
    }

    @Test
    public void resetStartsNewRunAndClearsHandledCompletionHistory() {
        MysteryAutoSwitchStateMachine machine = machine();
        switchToLibrary(machine);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertReturn(machine.onSnapshot(completed(LIBRARY)), INITIAL, LIBRARY);
        assertNone(machine.onSnapshot(active(GATE)));
        machine.reset("new-initial");

        assertTrue(machine.getHandledCompletedCheckpoints().isEmpty());
        assertNull(machine.getActiveCheckpointName());
        assertNull(machine.getActiveTargetRouteId());
        switchToLibrary(machine);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertReturn(machine.onSnapshot(completed(LIBRARY)), "new-initial", LIBRARY);
    }

    @Test
    public void initialRouteAsCheckpointFinishesWithoutRedundantReturnAction() {
        MysteryAutoSwitchStateMachine machine = new MysteryAutoSwitchStateMachine(INITIAL,
                config(MysteryEntryPolicy.NEAREST_POINT, new CheckpointRouteMapping(LIBRARY, INITIAL)));

        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertSwitch(machine.onSnapshot(active(LIBRARY)), INITIAL, LIBRARY);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertEquals(LIBRARY, machine.getActiveCheckpointName());
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertNull(machine.getActiveCheckpointName());
        assertNull(machine.getActiveTargetRouteId());
        assertEquals(Set.of(LIBRARY), machine.getHandledCompletedCheckpoints());
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertNone(machine.onSnapshot(active(LIBRARY)));
    }

    @Test
    public void missingInitialRouteNeverEmitsInvalidReturn() {
        for (String initial : new String[] {null, "", " "}) {
            MysteryAutoSwitchStateMachine machine = new MysteryAutoSwitchStateMachine(initial,
                    defaultConfig());
            switchToLibrary(machine);

            assertNone(machine.onSnapshot(completed(LIBRARY)));
            assertNone(machine.onSnapshot(completed(LIBRARY)));
            assertEquals(LIBRARY, machine.getActiveCheckpointName());
        }
    }

    @Test
    public void configurableStabilityAllowsOneOrThreeFrames() {
        MysteryAutoSwitchStateMachine immediate = new MysteryAutoSwitchStateMachine(INITIAL,
                defaultConfig(), 1);
        assertSwitch(immediate.onSnapshot(active(LIBRARY)), LIBRARY_ROUTE, LIBRARY);
        assertReturn(immediate.onSnapshot(pending()), INITIAL, LIBRARY);

        MysteryAutoSwitchStateMachine slower = new MysteryAutoSwitchStateMachine(INITIAL,
                defaultConfig(), 3);
        assertNone(slower.onSnapshot(active(LIBRARY)));
        assertNone(slower.onSnapshot(active(LIBRARY)));
        assertSwitch(slower.onSnapshot(active(LIBRARY)), LIBRARY_ROUTE, LIBRARY);
        assertNone(slower.onSnapshot(pending()));
        assertNone(slower.onSnapshot(pending()));
        assertReturn(slower.onSnapshot(pending()), INITIAL, LIBRARY);
    }

    @Test
    public void nonpositiveStabilityIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new MysteryAutoSwitchStateMachine(INITIAL, defaultConfig(), 0));
        assertThrows(IllegalArgumentException.class,
                () -> new MysteryAutoSwitchStateMachine(INITIAL, defaultConfig(), -1));
    }

    @Test
    public void handledCompletionHistoryIsImmutableCopy() {
        MysteryAutoSwitchStateMachine machine = machine();
        Set<String> before = machine.getHandledCompletedCheckpoints();
        switchToLibrary(machine);
        assertNone(machine.onSnapshot(completed(LIBRARY)));
        assertReturn(machine.onSnapshot(completed(LIBRARY)), INITIAL, LIBRARY);

        assertTrue(before.isEmpty());
        assertFalse(machine.getHandledCompletedCheckpoints().isEmpty());
        assertThrows(UnsupportedOperationException.class,
                () -> machine.getHandledCompletedCheckpoints().clear());
    }

    private static MysteryAutoSwitchStateMachine machine() {
        return new MysteryAutoSwitchStateMachine(INITIAL, defaultConfig());
    }

    private static MysteryFeatureConfig defaultConfig() {
        return config(MysteryEntryPolicy.NEAREST_POINT,
                new CheckpointRouteMapping(LIBRARY, LIBRARY_ROUTE),
                new CheckpointRouteMapping(GATE, GATE_ROUTE));
    }

    private static MysteryFeatureConfig config(MysteryEntryPolicy policy,
            CheckpointRouteMapping... mappings) {
        return new MysteryFeatureConfig(true, policy, List.of(mappings));
    }

    private static CheckpointCardSnapshot active(String... names) {
        return new CheckpointCardSnapshot(true, false, List.of(names), List.of());
    }

    private static CheckpointCardSnapshot completed(String name) {
        return new CheckpointCardSnapshot(true, false, List.of(), List.of(name));
    }

    private static CheckpointCardSnapshot pending() {
        return new CheckpointCardSnapshot(true, true, List.of(), List.of());
    }

    private static void switchToLibrary(MysteryAutoSwitchStateMachine machine) {
        assertNone(machine.onSnapshot(active(LIBRARY)));
        assertSwitch(machine.onSnapshot(active(LIBRARY)), LIBRARY_ROUTE, LIBRARY);
    }

    private static void assertNone(MysteryRouteSwitchAction action) {
        assertSame(MysteryRouteSwitchAction.Type.NONE, action.getType());
    }

    private static void assertSwitch(MysteryRouteSwitchAction action, String route, String name) {
        assertSame(MysteryRouteSwitchAction.Type.SWITCH_TO_CHECKPOINT, action.getType());
        assertEquals(route, action.getTargetRouteId());
        assertEquals(name, action.getCheckpointName());
        assertFalse(action.getReason().isEmpty());
    }

    private static void assertReturn(MysteryRouteSwitchAction action, String route, String name) {
        assertSame(MysteryRouteSwitchAction.Type.RETURN_TO_INITIAL, action.getType());
        assertEquals(route, action.getTargetRouteId());
        assertEquals(name, action.getCheckpointName());
        assertFalse(action.getReason().isEmpty());
    }
}
