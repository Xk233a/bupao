package com.acooldog.toolbox.mystery.ui;

import com.acooldog.toolbox.config.SimulationPrefsStore;
import com.acooldog.toolbox.mystery.domain.CheckpointRouteMapping;
import com.acooldog.toolbox.mystery.domain.MysteryEntryPolicy;
import com.acooldog.toolbox.mystery.domain.MysteryFeatureConfig;
import com.acooldog.toolbox.route.domain.service.RouteSimulationEngine;

import java.util.ArrayList;
import java.util.List;

public final class MysteryPrefsBridge {
    private MysteryPrefsBridge() {
    }

    public static MysteryFeatureConfig load(SimulationPrefsStore store) {
        List<CheckpointRouteMapping> mappings = new ArrayList<>();
        for (SimulationPrefsStore.MysteryMappingRecord record : store.getMysteryMappings()) {
            mappings.add(new CheckpointRouteMapping(record.checkpointName, record.routeId));
        }
        return new MysteryFeatureConfig(store.isMysteryEnabled(),
                MysteryEntryPolicy.fromPrefValue(store.getMysteryEntryPolicy()), mappings);
    }

    public static MysteryFeatureConfig save(SimulationPrefsStore store, MysteryFeatureConfig config) {
        List<SimulationPrefsStore.MysteryMappingRecord> records = new ArrayList<>();
        for (CheckpointRouteMapping mapping : config.getMappings()) {
            records.add(new SimulationPrefsStore.MysteryMappingRecord(
                    mapping.getCheckpointName(), mapping.getRouteId()));
        }
        store.saveMysterySettings(config.isEnabled(), config.getEntryPolicy().getPrefValue(), records);
        return config;
    }

    public static RouteSimulationEngine.EntryPolicy toEnginePolicy(MysteryEntryPolicy policy) {
        return policy == MysteryEntryPolicy.ROUTE_START
                ? RouteSimulationEngine.EntryPolicy.ROUTE_START
                : RouteSimulationEngine.EntryPolicy.NEAREST_POINT;
    }

    public static MysteryEntryPolicy fromEnginePolicy(RouteSimulationEngine.EntryPolicy policy) {
        return policy == RouteSimulationEngine.EntryPolicy.ROUTE_START
                ? MysteryEntryPolicy.ROUTE_START : MysteryEntryPolicy.NEAREST_POINT;
    }
}
