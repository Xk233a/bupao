package com.acooldog.toolbox.route.presentation;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import com.acooldog.toolbox.R;
import com.acooldog.toolbox.config.SimulationPrefsStore;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.acooldog.toolbox.route.domain.model.RouteDefinition;
import com.acooldog.toolbox.route.domain.model.RoutePoint;
import com.acooldog.toolbox.route.domain.model.RouteSimulationConfig;
import com.acooldog.toolbox.route.domain.model.RouteShareInfo;
import com.acooldog.toolbox.route.domain.model.SimulationFrame;
import com.acooldog.toolbox.route.domain.service.LocationSimulationGateway;
import com.acooldog.toolbox.route.domain.service.RouteSimulationEngine;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class RouteRunViewModel extends AndroidViewModel {
    private final MutableLiveData<List<RouteDefinition>> routes;
    private final MutableLiveData<RouteDefinition> selectedRoute;
    private final MutableLiveData<SimulationFrame> simulationFrame;
    private final MutableLiveData<Long> simulationCompletedEvent;
    private final MutableLiveData<Boolean> resumable;
    private final MutableLiveData<Boolean> running;
    private final MutableLiveData<Boolean> inTransition = new MutableLiveData<>(false);
    private final MutableLiveData<Integer> queuedRouteCount = new MutableLiveData<>(0);
    private final Handler handler;
    private final RouteModule routeModule;
    private RouteSimulationEngine simulationEngine;
    private LocationSimulationGateway locationSimulationGateway;
    private RouteSimulationConfig simulationConfig;
    private String activeRouteId;
    private RouteDefinition editOriginal;
    public RouteDefinition getEditOriginal() { return editOriginal; }
    public void setEditOriginal(RouteDefinition original) { editOriginal = original; }
    private final ServiceGateway gateway;
    private final SimulationPrefsStore prefs;
    private final java.util.concurrent.ExecutorService loader = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final MutableLiveData<Integer> loadNotice = new MutableLiveData<>();
    private boolean loaded, cleared, linked;
    private long runId;
    private long nextTick;
    private double linkedRemainder;
    public double getLinkedRemainder() { return linkedRemainder; }
    public void setLinkedRemainder(double value) { linkedRemainder = value; }


    private final Runnable simulationRunnable = new Runnable() {
        @Override
        public void run() {
            if (!canSimulate()) {
                running.setValue(false);
                updateSimulationAvailability();
                return;
            }

            SimulationFrame frame = advanceSimulationOnceAndGetFrame();
            if (frame == null || frame.isFinished() || simulationConfig == null || !Boolean.TRUE.equals(running.getValue())) {
                return;
            }
            long period = simulationConfig.getTickMillis();
            nextTick += period;
            // Compensate rendering time, but cap catch-up after a long suspension.
            nextTick = Math.max(nextTick, SystemClock.uptimeMillis() - 2 * period);
            handler.postAtTime(this, nextTick);
        }
    };

    public RouteRunViewModel(@NonNull Application application) {
        super(application);
        gateway = new ServiceGateway(application);
        prefs = new SimulationPrefsStore(application);
        routes = new MutableLiveData<>(new ArrayList<>());
        selectedRoute = new MutableLiveData<>();
        simulationFrame = new MutableLiveData<>();
        simulationCompletedEvent = new MutableLiveData<>();
        resumable = new MutableLiveData<>(false);
        running = new MutableLiveData<>(false);
        handler = new Handler(Looper.getMainLooper());
        routeModule = RouteModule.from(application);
    }

    public LiveData<List<RouteDefinition>> getRoutes() {
        return routes;
    }

    public LiveData<RouteDefinition> getSelectedRoute() {
        return selectedRoute;
    }

    public LiveData<SimulationFrame> getSimulationFrame() {
        return simulationFrame;
    }

    public LiveData<Long> getSimulationCompletedEvent() {
        return simulationCompletedEvent;
    }

    public LiveData<Boolean> isResumable() {
        return resumable;
    }

    public LiveData<Boolean> isRunning() {
        return running;
    }

    public LiveData<Boolean> isInTransition() {
        return inTransition;
    }

    public LiveData<Integer> getQueuedRouteCount() {
        return queuedRouteCount;
    }

    public void switchSimulationRoute(RouteDefinition routeDefinition) {
        switchSimulationRoute(routeDefinition, RouteSimulationEngine.EntryPolicy.NEAREST_POINT);
    }

    public boolean switchSimulationRoute(RouteDefinition routeDefinition, RouteSimulationEngine.EntryPolicy policy) {
        if (!RouteSimulationEngine.hasDistance(routeDefinition) || simulationEngine == null || simulationEngine.isFinished()) {
            return false;
        }
        simulationEngine.switchRoute(routeDefinition, policy);
        syncActiveRouteFromEngine();
        updateTransitionState();
        updateSimulationAvailability();
        return true;
    }

    public void enqueueSimulationRoute(RouteDefinition routeDefinition) {
        if (!RouteSimulationEngine.hasDistance(routeDefinition) || simulationEngine == null) {
            return;
        }
        simulationEngine.enqueueRoute(routeDefinition);
        updateTransitionState();
    }

    public void clearSimulationRouteQueue() {
        if (simulationEngine == null) {
            return;
        }
        simulationEngine.clearRouteQueue();
        updateTransitionState();
    }

    private void syncActiveRouteFromEngine() {
        if (simulationEngine == null) {
            return;
        }
        RouteDefinition active = simulationEngine.getActiveRoute();
        if (active != null && !active.getId().equals(activeRouteId)) {
            activeRouteId = active.getId();
            selectedRoute.setValue(active);
            updateRouteInCollection(active);
        }
    }

    private void updateTransitionState() {
        if (simulationEngine == null) {
            inTransition.setValue(false);
            queuedRouteCount.setValue(0);
            return;
        }
        inTransition.setValue(simulationEngine.isInTransition());
        queuedRouteCount.setValue(simulationEngine.getQueuedRouteCount());
    }

    public LiveData<Integer> getRouteLoadNotice() { return loadNotice; }

    public void loadRoutes(String selectedId) {
        if (loaded) return;
        loaded = true;
        loader.execute(() -> {
            List<String> skipped = new ArrayList<>();
            try {
                List<RouteDefinition> result = routeModule.getRoutesUseCase().scan(skipped);
                handler.post(() -> {
                    if (cleared) return;
                    routes.setValue(result);
                    if (!skipped.isEmpty()) loadNotice.setValue(R.string.route_skipped);
                    if (selectedRoute.getValue() != null || selectedId == null) return;
                    for (RouteDefinition item : result) {
                        if (selectedId.equals(item.getId())) { selectRoute(item); break; }
                    }
                });
            } catch (Exception e) { loadNotice.postValue(R.string.route_load_failed); }
        });
    }

    public void selectRoute(RouteDefinition routeDefinition) {
        selectedRoute.setValue(routeDefinition);
        updateRouteInCollection(routeDefinition);
        updateSimulationAvailability();
    }

    public RouteDefinition saveRoute(String routeName, List<RoutePoint> points, RouteShareInfo shareInfo) throws IOException {
        RouteDefinition routeDefinition = routeModule.saveRouteUseCase().execute(routeName, points, shareInfo);
        routes.postValue(routeModule.getRoutesUseCase().execute());
        selectedRoute.postValue(routeDefinition);
        return routeDefinition;
    }

    public boolean isLinked() { return linked && Boolean.TRUE.equals(running.getValue()); }
    public void reloadServiceSettings() { gateway.reload(); }

    public void startSession(RouteSimulationConfig config, RoutePoint seed, boolean stepMode) {
        handler.removeCallbacks(simulationRunnable);
        try {
            prepareSimulation(config, gateway);
            gateway.start(seed);
            acknowledgeCompletion();
            runId++;
            linked = stepMode;
            if (!linked) {
                nextTick = SystemClock.uptimeMillis();
                simulationRunnable.run();
            }
        } catch (RuntimeException failure) {
            stopSimulation();
            throw failure;
        }
    }

    public void acknowledgeCompletion() {
        prefs.setRouteCompletionPending(false);
        simulationCompletedEvent.setValue(null);
    }

    private void complete() {
        prefs.setRouteCompletionPending(true);
        stopSimulation();
        simulationCompletedEvent.setValue(runId);
    }

    public SimulationFrame advanceSimulationOnceAndGetFrame() {
        if (!canSimulate()) {
            running.setValue(false);
            updateSimulationAvailability();
            return null;
        }
        if (simulationEngine == null || simulationConfig == null) {
            stopSimulation();
            return null;
        }
        SimulationFrame nextFrame = simulationEngine.next();
        syncActiveRouteFromEngine();
        updateTransitionState();
        simulationFrame.setValue(nextFrame);
        locationSimulationGateway.pushLocation(
                nextFrame.getPoint().getWgsLongitude(),
                nextFrame.getPoint().getWgsLatitude(),
                nextFrame.getPoint().getAltitude(),
                nextFrame.getSpeedMetersPerSecond(),
                nextFrame.getBearing()
        );
        if (nextFrame.isFinished()) {
            complete();
            return nextFrame;
        }
        return nextFrame;
    }

    public boolean advanceSimulationOnce() {
        return advanceSimulationOnceAndGetFrame() != null;
    }

    public void pauseSimulation() {
        handler.removeCallbacks(simulationRunnable);
        locationSimulationGateway = null;
        running.setValue(false);
        updateSimulationAvailability();
    }

    public void updateSimulationConfig(RouteSimulationConfig config) {
        if (config == null || simulationEngine == null) {
            return;
        }
        simulationConfig = config;
        simulationEngine.updateConfig(config);
        if (simulationEngine.isFinished()) {
            complete();
            return;
        }
        if (!linked && Boolean.TRUE.equals(running.getValue())) {
            handler.removeCallbacks(simulationRunnable);
            nextTick = SystemClock.uptimeMillis() + simulationConfig.getTickMillis();
            handler.postAtTime(simulationRunnable, nextTick);
        }
        updateSimulationAvailability();
    }

    public void replaceSelectedRoute(RouteDefinition routeDefinition) {
        if (!RouteSimulationEngine.hasDistance(routeDefinition)) {
            return;
        }
        selectedRoute.setValue(routeDefinition);
        if (simulationEngine != null
                && activeRouteId != null
                && activeRouteId.equals(routeDefinition.getId())) {
            simulationEngine.updateRoute(routeDefinition);
        }
        updateSimulationAvailability();
    }

    public boolean hasActiveSimulation() {
        return simulationEngine != null && !simulationEngine.isFinished();
    }

    public boolean hasResumableSimulationForSelectedRoute() {
        return hasActiveSimulation()
                && !Boolean.TRUE.equals(running.getValue())
                && isSelectedRouteActive();
    }

    public void stopSimulation() {
        gateway.stop();
        linked = false;
        handler.removeCallbacks(simulationRunnable);
        simulationEngine = null;
        linkedRemainder = 0;
        activeRouteId = null;
        locationSimulationGateway = null;
        simulationConfig = null;
        running.setValue(false);
        updateTransitionState();
        updateSimulationAvailability();
    }

    @Override
    protected void onCleared() {
        cleared = true;
        loader.shutdownNow();
        stopSimulation();
        super.onCleared();
    }

    private boolean canSimulate() {
        return simulationEngine != null && simulationConfig != null && locationSimulationGateway != null;
    }

    private void prepareSimulation(RouteSimulationConfig config, LocationSimulationGateway gateway) {
        RouteDefinition routeDefinition = selectedRoute.getValue();
        if (routeDefinition == null) {
            throw new IllegalStateException("No route selected");
        }
        simulationConfig = config;
        locationSimulationGateway = gateway;
        if (simulationEngine != null
                && !simulationEngine.isFinished()
                && routeDefinition.getId().equals(activeRouteId)) {
            simulationEngine.updateConfig(config);
        } else {
            simulationEngine = routeModule.createRouteSimulationEngineUseCase().execute(routeDefinition, config);
            activeRouteId = routeDefinition.getId();
        }
        running.setValue(true);
        updateTransitionState();
        updateSimulationAvailability();
    }

    private boolean isSelectedRouteActive() {
        RouteDefinition routeDefinition = selectedRoute.getValue();
        return routeDefinition != null
                && activeRouteId != null
                && activeRouteId.equals(routeDefinition.getId());
    }

    private void updateSimulationAvailability() {
        resumable.setValue(
                simulationEngine != null
                        && !simulationEngine.isFinished()
                        && !Boolean.TRUE.equals(running.getValue())
                        && isSelectedRouteActive()
        );
    }

    private void updateRouteInCollection(RouteDefinition routeDefinition) {
        if (routeDefinition == null) {
            return;
        }
        List<RouteDefinition> currentRoutes = routes.getValue();
        if (currentRoutes == null || currentRoutes.isEmpty()) {
            return;
        }
        List<RouteDefinition> updatedRoutes = new ArrayList<>(currentRoutes);
        for (int index = 0; index < updatedRoutes.size(); index++) {
            RouteDefinition existing = updatedRoutes.get(index);
            if (existing != null && routeDefinition.getId().equals(existing.getId())) {
                updatedRoutes.set(index, routeDefinition);
                routes.setValue(updatedRoutes);
                return;
            }
        }
    }
}
