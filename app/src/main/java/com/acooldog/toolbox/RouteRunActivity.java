package com.acooldog.toolbox;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.ActionBar;
import com.acooldog.toolbox.ui.FloatingRouteWindow;
import androidx.compose.ui.platform.ComposeView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.Observer;
import androidx.lifecycle.ViewModelProvider;

import com.baidu.mapapi.map.BaiduMap;
import com.baidu.mapapi.map.BitmapDescriptor;
import com.baidu.mapapi.map.BitmapDescriptorFactory;
import com.baidu.mapapi.map.MapStatus;
import com.baidu.mapapi.map.MapStatusUpdate;
import com.baidu.mapapi.map.MapStatusUpdateFactory;
import com.baidu.mapapi.map.MapView;
import com.baidu.mapapi.map.Marker;
import com.baidu.mapapi.map.MarkerOptions;
import com.baidu.mapapi.map.OverlayOptions;
import com.baidu.mapapi.map.Polyline;
import com.baidu.mapapi.map.PolylineOptions;
import com.baidu.mapapi.model.LatLng;
import com.baidu.mapapi.model.LatLngBounds;
import com.acooldog.toolbox.nfc.data.AndroidNfcPayloadDispatcher;
import com.acooldog.toolbox.nfc.domain.NfcPayload;
import com.acooldog.toolbox.nfc.domain.NfcPayloadDispatchResult;
import com.acooldog.toolbox.nfc.domain.SendNfcPayloadUseCase;
import com.acooldog.toolbox.config.InternalAuthStore;
import com.acooldog.toolbox.config.SimulationPrefsStore;
import com.acooldog.toolbox.mystery.runtime.MysteryRuntimeController;
import com.acooldog.toolbox.mystery.ui.MysteryPrefsBridge;
import com.acooldog.toolbox.ui.RouteDialogs;
import com.acooldog.toolbox.ui.SimulationDraft;
import com.acooldog.toolbox.route.domain.model.RouteDefinition;
import com.acooldog.toolbox.route.domain.model.RoutePoint;
import com.acooldog.toolbox.route.domain.model.RouteSimulationConfig;
import com.acooldog.toolbox.route.domain.model.RouteShareInfo;
import com.acooldog.toolbox.route.domain.service.RouteEditUtils;
import com.acooldog.toolbox.route.domain.service.RouteSimulationEngine;
import com.acooldog.toolbox.route.domain.service.LocationSimulationGateway;
import com.acooldog.toolbox.route.presentation.RouteRunViewModel;
import com.acooldog.toolbox.share.domain.model.SharedNfcEntry;
import com.acooldog.toolbox.share.domain.model.SharedRoutePayload;
import com.acooldog.toolbox.share.domain.model.SharedRouteSummary;
import com.acooldog.toolbox.share.domain.model.SharedSimulationConfigEntry;
import com.acooldog.toolbox.share.presentation.ShareModule;
import com.acooldog.toolbox.service.ServiceGo;
import com.acooldog.toolbox.ui.RunPanelBinding;
import com.acooldog.toolbox.ui.RunPanelState;
import com.acooldog.toolbox.utils.GoUtils;
import com.acooldog.toolbox.utils.MapUtils;
import com.acooldog.toolbox.utils.SearchSortUtils;
import com.elvishew.xlog.XLog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.view.ViewGroup;

public class RouteRunActivity extends BaseActivity {
    public static final String EXTRA_ROUTE_ID = "route_id";
    public static final String EXTRA_SHARED_ROUTE_ID = "shared_route_id";
    public static final String EXTRA_SHARED_ROUTE_NAME = "shared_route_name";
    public static final String EXTRA_PENDING_NFC_URL = "pending_nfc_url";
    public static final String EXTRA_PENDING_NFC_PACKAGE = "pending_nfc_package";
    public static final String EXTRA_PENDING_NFC_SOURCE = "pending_nfc_source";
    private static final String ROUTE_EDIT_MARKER_INDEX_KEY = "route_edit_marker_index";
    private static final String ROUTE_EDIT_MARKER_TYPE_KEY = "route_edit_marker_type";
    private static final String ROUTE_EDIT_MARKER_TYPE_VERTEX = "route_edit_vertex";
    private static final long REMINDER_REPLAY_INTERVAL_MILLIS = 5000L;
    private static final long[] COMPLETION_VIBRATION_PATTERN = new long[] {0L, 400L, 300L};
    private static final int MAX_EDITABLE_ROUTE_VERTICES = 24;
    private static final double ROUTE_INSERT_MAX_DISTANCE_METERS = 20d;
    private static final float ROUTE_INSERT_SCREEN_HIT_SLOP_DP = 28f;

    private RouteRunViewModel viewModel;
    private MapView mapView;
    private BaiduMap baiduMap;
    private RunPanelState panelState;
    private View bottomControlLayout;
    private Marker simulationMarker;
    private BitmapDescriptor simulationProgressDescriptor;
    private BitmapDescriptor routeEditVertexDescriptor;
    private BitmapDescriptor routeEditVertexSelectedDescriptor;
    private ServiceGo.ServiceGoBinder serviceBinder;
    private boolean bound;
    private boolean mockLocationPromptShown;
    private boolean restoringSimulationPrefs;
    private boolean realRunLinkRunning;
    private boolean pendingRealRunLinkStart;
    private boolean panelCollapsed;
    private boolean liveRouteEditEnabled;
    private boolean liveRouteEditVerticesVisible;
    private boolean routeEditTapCandidate;
    private boolean suppressNextRouteEditTap;
    private View privacyMaskPanel;
    private ExecutorService ioExecutor;
    private SimulationPrefsStore prefsStore;
    private MysteryRuntimeController mysteryRuntimeController;
    private final Observer<Boolean> mysteryRunningObserver = running -> {
        if (!Boolean.TRUE.equals(running)) {
            mysteryRuntimeController.onSimulationPausedOrStopped();
        }
    };
    private final Observer<RouteDefinition> mysteryRouteObserver = route ->
            mysteryRuntimeController.onSelectedRouteChanged(route == null ? null : route.getId());
    private SendNfcPayloadUseCase sendNfcPayloadUseCase;
    private SensorManager sensorManager;
    private Sensor stepCounterSensor;
    private Sensor stepDetectorSensor;
    private float initialStepCounterValue = -1f;
    private float lastStepCounterValue = -1f;
    private double pendingLinkedDistanceMeters;
    private PendingMotion pendingMotion;
    private long lastHandledCompletionToken = -1L;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Ringtone activeReminderRingtone;
    private EditText settingsLinkRatioLeftInput;
    private EditText settingsLinkRatioRightInput;
    private EditText settingsStepsPerMeterInput;
    private EditText settingsLoopInput;
    private SeekBar settingsSatelliteSeekBar;
    private TextView settingsSatelliteValueView;
    private RadioGroup settingsSignalQualityGroup;
    private SeekBar settingsHdopSeekBar;
    private TextView settingsHdopValueView;
    private SeekBar settingsUpdateIntervalSeekBar;
    private TextView settingsUpdateIntervalValueView;
    private Switch settingsNetworkSimulationSwitch;
    private Switch settingsDynamicIntensitySwitch;
    private EditText settingsIntensityRangeInput;
    private SeekBar settingsIntensityFrequencySeekBar;
    private TextView settingsIntensityFrequencyValueView;
    private Switch settingsPathVariationSwitch;
    private EditText settingsPathVariationInput;
    private Switch settingsAltitudeVariationSwitch;
    private EditText settingsAltitudeBaseInput;
    private EditText settingsAltitudeVariationRangeInput;
    private EditText settingsAltitudeHeightInput;
    private SeekBar settingsAltitudeProbabilitySeekBar;
    private TextView settingsAltitudeProbabilityValueView;
    private Switch settingsFloatingWindowSwitch;
    private SeekBar settingsFloatingWindowScaleSeekBar;
    private SeekBar settingsFloatingWindowButtonSizeSeekBar;
    private TextView settingsFloatingWindowScaleView;
    private TextView settingsFloatingWindowButtonSizeView;
    private View settingsFloatingWindowPreview;
    private final Runnable reminderReplayRunnable = this::replayCompletionReminder;
    private Vibrator vibrator;
    private int selectedEditableRoutePointIndex = -1;
    private int suppressRouteMarkerSelectionIndex = -1;
    private int routeEditTapSlopPx;
    private int routeEditRouteHitSlopPx;
    private float routeEditTapDownX;
    private float routeEditTapDownY;
    private NfcPayload pendingSimulationNfcPayload;
    private boolean completionNoticePending;
    private String selectedRouteIdForEditState;
    private RouteDefinition originalEditableRouteDefinition;
    private WindowManager floatingWindowManager;
    private ComposeView floatingWindowRoot;
    private FloatingRouteWindow floatingUi;
    private MapView floatingWindowMapView;
    private BaiduMap floatingWindowBaiduMap;
    private WindowManager.LayoutParams floatingWindowLayoutParams;
    private Marker floatingWindowMarker;
    private boolean floatingWindowVisible;
    private double floatingWindowBdLongitude;
    private double floatingWindowBdLatitude;
    private boolean floatingWindowHasPoint;
    private float floatingWindowDragStartRawX;
    private float floatingWindowDragStartRawY;
    private int floatingWindowDragStartX;
    private int floatingWindowDragStartY;
    private float floatingWindowResizeStartRawX;
    private float floatingWindowResizeStartRawY;
    private float floatingWindowResizeStartScale;
    private final List<Integer> editableRoutePointIndices = new ArrayList<>();
    private final Runnable showFloatingWindowRetryRunnable = this::maybeShowFloatingWindow;

    private final ActivityResultLauncher<Intent> mysteryProjectionPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (mysteryRuntimeController != null) {
                    mysteryRuntimeController.onProjectionPermissionResult(result.getResultCode(), result.getData());
                }
            });

    private final ActivityResultLauncher<String> activityRecognitionPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    if (pendingRealRunLinkStart) {
                        pendingRealRunLinkStart = false;
                        beginRealRunLink();
                    }
                } else {
                    pendingRealRunLinkStart = false;
                    stopLinkedSimulationState();
                    GoUtils.DisplayToast(this, getString(R.string.route_link_permission_denied));
                }
            });

    private final SensorEventListener stepSensorListener = new SensorEventListener() {
        @Override
        public void onSensorChanged(SensorEvent event) {
            if (!realRunLinkRunning || event == null || event.sensor == null) {
                return;
            }
            if (event.sensor.getType() == Sensor.TYPE_STEP_COUNTER) {
                handleStepCounterEvent(event);
            } else if (event.sensor.getType() == Sensor.TYPE_STEP_DETECTOR) {
                int steps = Math.max(1, Math.round(event.values[0]));
                consumeDetectedSteps(steps);
            }
        }

        @Override
        public void onAccuracyChanged(Sensor sensor, int accuracy) {
            // No-op.
        }
    };

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            serviceBinder = (ServiceGo.ServiceGoBinder) service;
            flushPendingMotion();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            serviceBinder = null;
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_route_run);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
        }

        viewModel = new ViewModelProvider(this).get(RouteRunViewModel.class);
        mapView = findViewById(R.id.map_run);
        baiduMap = mapView.getMap();
        bottomControlLayout = findViewById(R.id.layout_run_bottom_control);
        privacyMaskPanel = findViewById(R.id.route_privacy_mask_panel);
        ioExecutor = Executors.newSingleThreadExecutor();
        prefsStore = new SimulationPrefsStore(getApplicationContext());
        mysteryRuntimeController = new MysteryRuntimeController(this, prefsStore, new MysteryRuntimeController.Host() {
            @Override
            public List<RouteDefinition> getRoutes() {
                return viewModel.getRoutes().getValue();
            }

            @Override
            public RouteDefinition getSelectedRoute() {
                return viewModel.getSelectedRoute().getValue();
            }

            @Override
            public boolean isSimulating() {
                return Boolean.TRUE.equals(viewModel.isRunning().getValue());
            }

            @Override
            public boolean switchRoute(RouteDefinition route, RouteSimulationEngine.EntryPolicy policy) {
                return viewModel.switchSimulationRoute(route, policy);
            }

            @Override
            public void requestProjectionPermission(Intent intent) {
                mysteryProjectionPermissionLauncher.launch(intent);
            }

            @Override
            public void showToast(String message) {
                GoUtils.DisplayToast(RouteRunActivity.this, message);
            }
        });
        // 模拟与自动切线在 Activity 退到后台后仍继续，UI 观察者依旧遵守页面生命周期。
        viewModel.isRunning().observeForever(mysteryRunningObserver);
        viewModel.getSelectedRoute().observeForever(mysteryRouteObserver);
        sendNfcPayloadUseCase = new SendNfcPayloadUseCase(new AndroidNfcPayloadDispatcher());
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        stepCounterSensor = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER);
        stepDetectorSensor = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR);
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        routeEditTapSlopPx = ViewConfiguration.get(this).getScaledTouchSlop();
        routeEditRouteHitSlopPx = Math.round(dp(ROUTE_INSERT_SCREEN_HIT_SLOP_DP));

        panelState = new RunPanelState();
        panelState.setRouteLabel(getString(R.string.route_current_none));
        panelState.setEditHint(getString(R.string.route_live_edit_hint_disabled));
        panelState.setToggleLabelRes(R.string.route_start_button);
        panelState.setLinkLabelRes(R.string.route_link_start_button);
        panelState.setOnToggle(this::toggleSimulation);
        panelState.setOnLoad(this::showLoadOptions);
        panelState.setOnSettings(this::showSimulationSettingsDialog);
        panelState.setOnLink(this::toggleRealRunLink);
        panelState.setOnCollapseToggle(this::togglePanelCollapsed);
        panelState.setOnCollapseChange(collapsed -> {
            panelCollapsed = collapsed;
            updatePanelCollapsedState();
        });
        panelState.setOnSpeedChange(value -> handleSimulationConfigInputChanged());
        panelState.setOnCadenceChange(value -> handleSimulationConfigInputChanged());
        panelState.setOnLoopChange(value -> handleSimulationConfigInputChanged());
        panelState.setOnSpeedFloatChange(value -> handleSimulationConfigInputChanged());
        panelState.setOnModeChange(mode -> {
            updateSimulationModeViews(getSelectedSimulationMode());
            if (!restoringSimulationPrefs) {
                persistSimulationPrefs();
                applySimulationConfigHotIfPossible();
                renderToggleButtonState();
            }
        });
        panelState.setOnLiveEditChange(this::handleLiveRouteEditToggle);
        panelState.setOnPickRoute(this::selectRouteByIdFromPicker);
        panelState.setOnSwitchRoute(this::switchSimulationRouteFromPicker);
        panelState.setOnEnqueueRoute(this::enqueueSimulationRouteFromPicker);
        panelState.setOnClearQueue(() -> viewModel.clearSimulationRouteQueue());
        RunPanelBinding.bind((ComposeView) bottomControlLayout, panelState);
        RunPanelBinding.bindMask((ComposeView) privacyMaskPanel);
        panelState.setOnCompletionAck(this::acknowledgeCompletionNotice);

        setupRouteEditingInteractions();
        restoreSimulationPrefs();
        panelCollapsed = true;
        updatePanelCollapsedState();
        capturePendingNfcPayload(getIntent());
        updateLiveRouteEditHint();

        observeViewModel();
        loadRoutes();
        promptMockLocationIfNeeded();

        String preselectedRouteId = getIntent().getStringExtra(EXTRA_ROUTE_ID);
        String preselectedSharedRouteId = getIntent().getStringExtra(EXTRA_SHARED_ROUTE_ID);
        if (!TextUtils.isEmpty(preselectedRouteId)) {
            try {
                viewModel.selectRouteById(preselectedRouteId);
            } catch (Exception ignored) {
                // Ignore and keep picker available.
            }
        } else if (!TextUtils.isEmpty(preselectedSharedRouteId)) {
            loadSharedRouteForSimulation(preselectedSharedRouteId, getIntent().getStringExtra(EXTRA_SHARED_ROUTE_NAME));
        } else {
            restoreLastRouteSelection();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (shouldHandleRouteEditActivityTouch(event)) {
            handleRouteEditMapTouch(event);
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        mainHandler.removeCallbacks(showFloatingWindowRetryRunnable);
        mapView.onResume();
        hideFloatingWindow();
        if (prefsStore.isRouteCompletionPending()) {
            completionNoticePending = true;
        }
        showPendingCompletionNoticeIfPossible();
    }

    @Override
    protected void onPause() {
        stopReminderFeedback();
        persistSimulationPrefs();
        mapView.onPause();
        super.onPause();
        mainHandler.postDelayed(showFloatingWindowRetryRunnable, 250L);
    }

    @Override
    protected void onStop() {
        maybeShowFloatingWindow();
        mainHandler.postDelayed(showFloatingWindowRetryRunnable, 600L);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (mysteryRuntimeController != null) {
            viewModel.isRunning().removeObserver(mysteryRunningObserver);
            viewModel.getSelectedRoute().removeObserver(mysteryRouteObserver);
            mysteryRuntimeController.onDestroy();
        }
        stopRealRunSensorListener();
        stopReminderFeedback();
        mainHandler.removeCallbacks(showFloatingWindowRetryRunnable);
        completionNoticePending = false;
        hideCompletionOverlay();
        removeFloatingWindow();
        viewModel.stopSimulation();
        if (bound) {
            unbindService(serviceConnection);
            bound = false;
        }
        if (ioExecutor != null) {
            ioExecutor.shutdownNow();
        }
        recycleMapDescriptors();
        mapView.onDestroy();
        super.onDestroy();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void observeViewModel() {
        viewModel.getSelectedRoute().observe(this, routeDefinition -> {
            if (routeDefinition == null) {
                panelState.setRouteLabel(getString(R.string.route_current_none));
                baiduMap.clear();
                simulationMarker = null;
                clearLiveRouteEditState(false);
                updatePrivacyMask(null);
                updateLiveRouteEditHint();
                renderToggleButtonState();
                return;
            }
            applySelectedRouteEditState(routeDefinition);
            panelState.setRouteLabel(getString(R.string.route_current_format, buildRouteLabel(routeDefinition)));
            drawRoute(routeDefinition, !liveRouteEditVerticesVisible);
            updatePrivacyMask(routeDefinition);
            updateFloatingWindowRoute(routeDefinition);
            persistSimulationPrefs();
            updateLiveRouteEditHint();
            renderToggleButtonState();
        });

        viewModel.getSimulationFrame().observe(this, simulationFrame -> {
            if (simulationFrame == null) {
                return;
            }
            LatLng latLng = new LatLng(
                    simulationFrame.getPoint().getBdLatitude(),
                    simulationFrame.getPoint().getBdLongitude()
            );
            if (simulationMarker == null) {
                simulationMarker = (Marker) baiduMap.addOverlay(new MarkerOptions()
                        .position(latLng)
                        .icon(getSimulationProgressDescriptor()));
            } else {
                simulationMarker.setPosition(latLng);
            }
            if (!liveRouteEditVerticesVisible) {
                baiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLng(latLng));
            }
            updateFloatingWindowPosition(
                    simulationFrame.getPoint().getWgsLongitude(),
                    simulationFrame.getPoint().getWgsLatitude()
            );
        });

        viewModel.isRunning().observe(this, isRunning -> {
            renderToggleButtonState();
            updateFloatingWindowControlsState();
        });

        viewModel.isResumable().observe(this, resumable -> {
            renderToggleButtonState();
            updateFloatingWindowControlsState();
        });

        viewModel.isInTransition().observe(this, inTransition ->
                panelState.setInTransition(Boolean.TRUE.equals(inTransition)));

        viewModel.getQueuedRouteCount().observe(this, count ->
                panelState.setQueuedCount(count == null ? 0 : count));

        viewModel.getSimulationCompletedEvent().observe(this, token -> {
            if (token == null || token == lastHandledCompletionToken) {
                return;
            }
            lastHandledCompletionToken = token;
            mysteryRuntimeController.onSimulationPausedOrStopped();
            stopLinkedSimulationState();
            prefsStore.setRouteCompletionPending(true);
            completionNoticePending = true;
            if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
                bringRouteRunToFrontForCompletion();
            }
            showPendingCompletionNoticeIfPossible();
        });
    }

    private void loadRoutes() {
        try {
            viewModel.refreshRoutes();
        } catch (Exception exception) {
            GoUtils.DisplayToast(this, "读取路线失败");
        }
    }

    private void showLoadOptions() {
        showRoutePicker();
    }

    private void showRoutePicker() {
        List<RouteDefinition> routes = viewModel.getRoutes().getValue();
        if (routes == null || routes.isEmpty()) {
            GoUtils.DisplayToast(this, "请先创建、导入或下载路线");
            return;
        }
        List<RunPanelState.PickerRoute> pickerRoutes = new ArrayList<>();
        for (RouteDefinition route : routes) {
            pickerRoutes.add(new RunPanelState.PickerRoute(route.getId(), buildRouteLabel(route)));
        }
        panelState.setPickerRoutes(pickerRoutes);
        panelState.setPickerSwitchMode(viewModel.hasActiveSimulation());
        panelState.setPickerVisible(true);
    }

    private void selectRouteByIdFromPicker(String routeId) {
        RouteDefinition route = findRouteById(routeId);
        if (route != null) {
            mysteryRuntimeController.onManualRouteChanged(routeId);
            viewModel.selectRoute(route);
        }
    }

    private void switchSimulationRouteFromPicker(String routeId) {
        RouteDefinition route = findRouteById(routeId);
        if (route == null) {
            return;
        }
        mysteryRuntimeController.onManualRouteChanged(routeId);
        viewModel.switchSimulationRoute(route);
        GoUtils.DisplayToast(this, getString(R.string.route_switch_started));
    }

    private void enqueueSimulationRouteFromPicker(String routeId) {
        RouteDefinition route = findRouteById(routeId);
        if (route == null) {
            return;
        }
        viewModel.enqueueSimulationRoute(route);
        GoUtils.DisplayToast(this, getString(R.string.route_enqueued));
    }

    @Nullable
    private RouteDefinition findRouteById(String routeId) {
        List<RouteDefinition> routes = viewModel.getRoutes().getValue();
        if (routes == null) {
            return null;
        }
        for (RouteDefinition route : routes) {
            if (route.getId().equals(routeId)) {
                return route;
            }
        }
        return null;
    }

    private void loadSharedRoutes() {
        if (!GoUtils.isNetworkAvailable(this)) {
            GoUtils.DisplayToast(this, getString(R.string.app_error_network));
            return;
        }
        GoUtils.DisplayToast(this, getString(R.string.route_shared_loading));
        ioExecutor.execute(() -> {
            try {
                List<SharedRouteSummary> routes = ShareModule.from(getApplicationContext())
                        .shareApiClient()
                        .getSharedRoutes();
                runOnUiThread(() -> showSharedRoutePicker(routes));
            } catch (Exception exception) {
                runOnUiThread(() -> GoUtils.DisplayToast(this, buildDetailedToast(R.string.route_shared_load_failed, exception)));
            }
        });
    }

    private void showSharedRoutePicker(List<SharedRouteSummary> routes) {
        if (routes == null || routes.isEmpty()) {
            GoUtils.DisplayToast(this, getString(R.string.route_shared_empty));
            return;
        }
        List<SearchableRouteItem> items = buildRouteItems(routes);
        List<String> labels = new ArrayList<>();
        for (SearchableRouteItem item : items) {
            labels.add(item.displayText);
        }
        RouteDialogs.pick(this, R.string.route_shared_pick_title, labels, index -> {
            SharedRouteSummary summary = items.get(index).summary;
            if (summary.isPrivacyMode()) {
                loadSharedRouteForSimulation(summary.getId(), summary.getName());
            } else {
                downloadSharedRoute(summary);
            }
        });
    }


    private void downloadSharedRoute(SharedRouteSummary summary) {
        GoUtils.DisplayToast(this, getString(R.string.route_shared_downloading));
        ioExecutor.execute(() -> {
            try {
                SharedRoutePayload payload = ShareModule.from(getApplicationContext())
                        .shareApiClient()
                        .getSharedRoute(summary.getId());
                String localName = TextUtils.isEmpty(payload.getName()) ? summary.getName() : payload.getName();
                viewModel.saveRoute(localName, payload.getPoints(), payload.toShareInfo(true));
                runOnUiThread(() -> GoUtils.DisplayToast(
                        this,
                        getString(payload.isPrivacyMode() ? R.string.route_shared_downloaded_private : R.string.route_shared_downloaded)
                ));
            } catch (Exception exception) {
                runOnUiThread(() -> GoUtils.DisplayToast(this, buildDetailedToast(R.string.route_shared_download_failed, exception)));
            }
        });
    }

    private void loadSharedRouteForSimulation(String shareId, @Nullable String fallbackName) {
        if (TextUtils.isEmpty(shareId)) {
            return;
        }
        if (!GoUtils.isNetworkAvailable(this)) {
            GoUtils.DisplayToast(this, getString(R.string.app_error_network));
            return;
        }
        GoUtils.DisplayToast(this, getString(R.string.route_shared_downloading));
        ioExecutor.execute(() -> {
            try {
                SharedRoutePayload payload = ShareModule.from(getApplicationContext())
                        .shareApiClient()
                        .getSharedRoute(shareId);
                String routeName = TextUtils.isEmpty(payload.getName()) ? fallbackName : payload.getName();
                if (TextUtils.isEmpty(routeName)) {
                    routeName = "shared_" + shareId;
                }
                RouteDefinition routeDefinition = new RouteDefinition(
                        "shared_preview_" + shareId,
                        routeName,
                        payload.getCreatedAt(),
                        System.currentTimeMillis(),
                        payload.getPoints(),
                        new java.io.File(getCacheDir(), "shared_preview_" + shareId + ".route.json"),
                        new RouteShareInfo(
                                shareId,
                                true,
                                payload.isPrivacyMode(),
                                true,
                                payload.getCreatedAt()
                        )
                );
                runOnUiThread(() -> {
                    viewModel.selectRoute(routeDefinition);
                    GoUtils.DisplayToast(
                            this,
                            getString(payload.isPrivacyMode() ? R.string.route_privacy_simulation_loaded : R.string.route_shared_downloaded)
                    );
                });
            } catch (Exception exception) {
                runOnUiThread(() -> GoUtils.DisplayToast(this, buildDetailedToast(R.string.route_shared_download_failed, exception)));
            }
        });
    }

    private void capturePendingNfcPayload(@Nullable Intent intent) {
        if (intent == null) {
            return;
        }
        String url = intent.getStringExtra(EXTRA_PENDING_NFC_URL);
        String packageName = intent.getStringExtra(EXTRA_PENDING_NFC_PACKAGE);
        if (TextUtils.isEmpty(url) || TextUtils.isEmpty(packageName)) {
            return;
        }
        String source = intent.getStringExtra(EXTRA_PENDING_NFC_SOURCE);
        pendingSimulationNfcPayload = new NfcPayload(
                url,
                packageName,
                TextUtils.isEmpty(source) ? "manual" : source
        );
        GoUtils.DisplayToast(this, getString(R.string.route_nfc_pending_dispatch));
        intent.removeExtra(EXTRA_PENDING_NFC_URL);
        intent.removeExtra(EXTRA_PENDING_NFC_PACKAGE);
        intent.removeExtra(EXTRA_PENDING_NFC_SOURCE);
    }

    private void simulateCampusRunEntry() {
        String url = prefsStore.getNfcUrl();
        String packageName = prefsStore.getNfcPackageName();
        if (TextUtils.isEmpty(url) || TextUtils.isEmpty(packageName)) {
            showNfcConfigChoiceDialog();
            return;
        }
        applyNfcConfigAndQueue(new SharedNfcEntry("", "", url, packageName, prefsStore.getNfcSource(), System.currentTimeMillis()));
    }

    private void showNfcConfigChoiceDialog() {
        RouteDialogs.decision(this, R.string.route_nfc_setup_title, R.string.route_nfc_setup_message,
                R.string.route_nfc_download_option, this::loadSharedNfcEntriesForSimulation,
                R.string.route_nfc_manual_option, this::showManualNfcInputDialog);
    }


    private void loadSharedNfcEntriesForSimulation() {
        if (!GoUtils.isNetworkAvailable(this)) {
            GoUtils.DisplayToast(this, getString(R.string.app_error_network));
            return;
        }
        GoUtils.DisplayToast(this, getString(R.string.nfc_download_loading));
        ioExecutor.execute(() -> {
            try {
                List<SharedNfcEntry> entries = ShareModule.from(getApplicationContext())
                        .shareApiClient()
                        .getSharedNfcEntries();
                runOnUiThread(() -> showSharedNfcPickerForSimulation(entries));
            } catch (Exception exception) {
                runOnUiThread(() -> GoUtils.DisplayToast(this, buildDetailedToast(R.string.nfc_download_failed, exception)));
            }
        });
    }

    private void showSharedNfcPickerForSimulation(List<SharedNfcEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            GoUtils.DisplayToast(this, getString(R.string.nfc_download_empty));
            return;
        }
        List<SearchableNfcItem> items = buildNfcItems(entries);
        List<String> labels = new ArrayList<>();
        for (SearchableNfcItem item : items) {
            labels.add(item.displayText);
        }
        RouteDialogs.pick(this, R.string.nfc_download_pick_title, labels,
                index -> applyNfcConfigAndQueue(items.get(index).entry));
    }


    private void showManualNfcInputDialog() {
        RouteDialogs.input(this, R.string.route_nfc_manual_title, null, R.string.route_nfc_manual_confirm,
                RouteDialogs.Field.NFC, prefsStore.getNfcUrl(), prefsStore.getNfcPackageName(),
                R.string.nfc_label_url, (url, packageName, checked) -> {
                    if (TextUtils.isEmpty(url)) {
                        GoUtils.DisplayToast(this, getString(R.string.nfc_mock_need_url));
                        return false;
                    }
                    if (TextUtils.isEmpty(packageName)) {
                        GoUtils.DisplayToast(this, getString(R.string.nfc_mock_need_package));
                        return false;
                    }
                    applyNfcConfigAndQueue(new SharedNfcEntry(
                            "", "", url, packageName, "manual", System.currentTimeMillis()));
                    return true;
                });
    }


    private void applyNfcConfigAndQueue(SharedNfcEntry entry) {
        String source = TextUtils.isEmpty(entry.getSource()) ? "manual" : entry.getSource();
        prefsStore.saveNfcConfig(entry.getUrl(), entry.getPackageName(), source);
        NfcPayload payload = new NfcPayload(entry.getUrl(), entry.getPackageName(), source);
        Boolean running = viewModel.isRunning().getValue();
        if (running != null && running) {
            dispatchNfcPayload(payload);
            return;
        }
        queuePendingSimulationNfcPayload(payload);
    }

    private void dispatchNfcPayload(NfcPayload payload) {
        NfcPayloadDispatchResult result = sendNfcPayloadUseCase.send(this, payload);
        if (result.getStatus() == NfcPayloadDispatchResult.Status.NDEF_SENT) {
            GoUtils.DisplayToast(this, getString(R.string.nfc_mock_sent));
            return;
        }
        if (result.getStatus() == NfcPayloadDispatchResult.Status.FALLBACK_VIEW_SENT) {
            GoUtils.DisplayToast(this, getString(R.string.nfc_mock_opened_browser));
            return;
        }
        String detail = result.getDetail();
        GoUtils.DisplayToast(
                this,
                getString(R.string.nfc_mock_failed) + (TextUtils.isEmpty(detail) ? "" : detail)
        );
    }

    private void queuePendingSimulationNfcPayload(@NonNull NfcPayload payload) {
        pendingSimulationNfcPayload = payload;
        GoUtils.DisplayToast(this, getString(R.string.route_nfc_pending_dispatch));
    }

    private void dispatchPendingSimulationNfcPayloadIfNeeded() {
        if (pendingSimulationNfcPayload == null) {
            return;
        }
        NfcPayload payload = pendingSimulationNfcPayload;
        pendingSimulationNfcPayload = null;
        dispatchNfcPayload(payload);
    }

    private void toggleSimulation() {
        Boolean running = viewModel.isRunning().getValue();
        if (running != null && running) {
            if (realRunLinkRunning) {
                stopLinkedSimulationState();
            }
            hideCompletionOverlay();
            hideFloatingWindow();
            viewModel.pauseSimulation();
            mysteryRuntimeController.onSimulationPausedOrStopped();
            renderToggleButtonState();
            GoUtils.DisplayToast(this, getString(R.string.route_simulation_paused));
            return;
        }

        RouteDefinition routeDefinition = viewModel.getSelectedRoute().getValue();
        if (routeDefinition == null) {
            GoUtils.DisplayToast(this, "请先选择路线");
            return;
        }
        if (!ensureSimulationReady()) {
            return;
        }

        try {
            RouteSimulationConfig config = buildSimulationConfig((RouteSimulationConfig.Mode) null);
            boolean resumeCurrentRoute = viewModel.hasResumableSimulationForSelectedRoute();
            prefsStore.setRouteCompletionPending(false);
            completionNoticePending = false;
            hideCompletionOverlay();
            ensureFloatingWindowPermissionIfNeeded();
            ensureServiceStarted(routeDefinition, resolveSimulationSeedPoint(routeDefinition, resumeCurrentRoute));
            viewModel.startSimulation(config, new ServiceGateway());
            mysteryRuntimeController.onSimulationStarting(routeDefinition);
            dispatchPendingSimulationNfcPayloadIfNeeded();
            renderToggleButtonState();
            GoUtils.DisplayToast(this, getString(
                    resumeCurrentRoute ? R.string.route_simulation_resumed : R.string.route_simulation_started
            ));
        } catch (IllegalArgumentException exception) {
            GoUtils.DisplayToast(this, exception.getMessage());
        } catch (Exception exception) {
            GoUtils.DisplayToast(this, buildDetailedToast(R.string.route_simulation_start_failed, exception));
        }
    }

    private void pauseSimulationFromFloatingWindow() {
        if (!Boolean.TRUE.equals(viewModel.isRunning().getValue())) {
            updateFloatingWindowControlsState();
            return;
        }
        if (realRunLinkRunning) {
            stopLinkedSimulationState();
        }
        hideCompletionOverlay();
        viewModel.pauseSimulation();
        mysteryRuntimeController.onSimulationPausedOrStopped();
        renderToggleButtonState();
        updateFloatingWindowControlsState();
        GoUtils.DisplayToast(this, getString(R.string.route_simulation_paused));
    }

    private void resumeSimulationFromFloatingWindow() {
        if (Boolean.TRUE.equals(viewModel.isRunning().getValue())) {
            updateFloatingWindowControlsState();
            return;
        }
        toggleSimulation();
        updateFloatingWindowControlsState();
    }

    private boolean ensureSimulationReady() {
        if (!GoUtils.isNetworkAvailable(this)) {
            GoUtils.DisplayToast(this, getResources().getString(R.string.app_error_network));
            return false;
        }
        if (!GoUtils.isGpsOpened(this)) {
            GoUtils.showEnableGpsDialog(this);
            return false;
        }
        if (!GoUtils.isAllowMockLocation(this)) {
            GoUtils.showEnableMockLocationDialog(this);
            return false;
        }
        return true;
    }

    private void promptMockLocationIfNeeded() {
        mainHandler.post(() -> {
            if (mockLocationPromptShown || isFinishing() || isDestroyed()) {
                return;
            }
            if (!GoUtils.isAllowMockLocation(this)) {
                mockLocationPromptShown = true;
                GoUtils.showEnableMockLocationDialog(this);
            }
        });
    }

    private void ensureServiceStarted(RouteDefinition routeDefinition, @Nullable RoutePoint seedPoint) {
        RoutePoint firstPoint = seedPoint == null ? routeDefinition.getPoints().get(0) : seedPoint;
        Intent serviceIntent = new Intent(this, ServiceGo.class);
        serviceIntent.putExtra(ServiceGo.LNG_MSG_ID, firstPoint.getWgsLongitude());
        serviceIntent.putExtra(ServiceGo.LAT_MSG_ID, firstPoint.getWgsLatitude());
        serviceIntent.putExtra(ServiceGo.ALT_MSG_ID, firstPoint.getAltitude());
        startForegroundService(serviceIntent);
        if (!bound) {
            bindService(serviceIntent, serviceConnection, BIND_AUTO_CREATE);
            bound = true;
        }
    }

    @Nullable
    private RoutePoint resolveSimulationSeedPoint(RouteDefinition routeDefinition, boolean resumeCurrentRoute) {
        if (!resumeCurrentRoute) {
            return routeDefinition.getPoints().get(0);
        }
        com.acooldog.toolbox.route.domain.model.SimulationFrame currentFrame = viewModel.getSimulationFrame().getValue();
        if (currentFrame != null && currentFrame.getPoint() != null) {
            return currentFrame.getPoint();
        }
        return routeDefinition.getPoints().get(0);
    }

    private void setupRouteEditingInteractions() {
        if (baiduMap == null) {
            return;
        }
        baiduMap.setOnPolylineClickListener(this::handleEditableRoutePolylineClick);
        baiduMap.setOnMarkerClickListener(this::handleRouteMarkerClick);
        baiduMap.setOnMapClickListener(new BaiduMap.OnMapClickListener() {
            @Override
            public void onMapClick(LatLng latLng) {
                // Route edit taps are handled from raw touch coordinates so taps on the polyline
                // still map back to the nearest route segment even when the overlay swallows clicks.
            }

            @Override
            public void onMapPoiClick(com.baidu.mapapi.map.MapPoi mapPoi) {
                // No-op.
            }
        });
    }

    private void handleLiveRouteEditToggle(boolean enabled) {
        RouteDefinition routeDefinition = viewModel.getSelectedRoute().getValue();
        if (enabled && routeDefinition != null && !canEditSelectedRouteLive(routeDefinition)) {
            GoUtils.DisplayToast(this, getString(R.string.route_live_edit_not_supported));
            setLiveRouteEditSwitchChecked(false);
            return;
        }
        if (enabled && routeDefinition != null) {
            originalEditableRouteDefinition = cloneRouteDefinition(routeDefinition);
        }
        if (!enabled && originalEditableRouteDefinition != null) {
            RouteDefinition routeToRestore = originalEditableRouteDefinition;
            liveRouteEditEnabled = false;
            originalEditableRouteDefinition = null;
            clearLiveRouteEditState(true);
            viewModel.replaceSelectedRoute(routeToRestore);
            updateLiveRouteEditHint();
            return;
        }
        liveRouteEditEnabled = enabled;
        clearLiveRouteEditState(true);
        if (routeDefinition != null) {
            if (enabled && canEditSelectedRouteLive(routeDefinition)) {
                liveRouteEditVerticesVisible = true;
                editableRoutePointIndices.addAll(resolveEditableRoutePointIndices(routeDefinition.getPoints()));
                drawRoute(routeDefinition, true);
            } else {
                drawRoute(routeDefinition, false);
            }
        }
        updateLiveRouteEditHint();
    }

    private void setLiveRouteEditSwitchChecked(boolean checked) {
        panelState.setLiveEditChecked(checked);
        liveRouteEditEnabled = checked;
    }

    private void applySelectedRouteEditState(@NonNull RouteDefinition routeDefinition) {
        if (!TextUtils.equals(selectedRouteIdForEditState, routeDefinition.getId())) {
            selectedRouteIdForEditState = routeDefinition.getId();
            clearLiveRouteEditState(true);
            if (liveRouteEditEnabled) {
                originalEditableRouteDefinition = cloneRouteDefinition(routeDefinition);
            }
        }
        if (liveRouteEditEnabled && !canEditSelectedRouteLive(routeDefinition)) {
            clearLiveRouteEditState(true);
        } else if (liveRouteEditEnabled && !liveRouteEditVerticesVisible) {
            liveRouteEditVerticesVisible = true;
            selectedEditableRoutePointIndex = -1;
            editableRoutePointIndices.clear();
            editableRoutePointIndices.addAll(resolveEditableRoutePointIndices(routeDefinition.getPoints()));
        }
    }

    private void clearLiveRouteEditState(boolean keepToggle) {
        liveRouteEditVerticesVisible = false;
        selectedEditableRoutePointIndex = -1;
        suppressRouteMarkerSelectionIndex = -1;
        routeEditTapCandidate = false;
        suppressNextRouteEditTap = false;
        editableRoutePointIndices.clear();
        if (!keepToggle) {
            selectedRouteIdForEditState = null;
            originalEditableRouteDefinition = null;
            setLiveRouteEditSwitchChecked(false);
        }
    }

    private boolean canEditSelectedRouteLive(@Nullable RouteDefinition routeDefinition) {
        return routeDefinition != null
                && !routeDefinition.shouldMaskMapForSimulation();
    }

    private boolean shouldHandleRouteEditActivityTouch(@Nullable MotionEvent event) {
        if (event == null || !liveRouteEditEnabled || !liveRouteEditVerticesVisible) {
            return false;
        }
        if (panelState != null && panelState.getCompletionVisible()) {
            return false;
        }
        if (privacyMaskPanel != null && privacyMaskPanel.getVisibility() == View.VISIBLE) {
            return false;
        }
        return isTouchInsideView(mapView, event) && !isTouchInsideView(bottomControlLayout, event);
    }

    private boolean isTouchInsideView(@Nullable View view, @NonNull MotionEvent event) {
        if (view == null || view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0) {
            return false;
        }
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        float rawX = event.getRawX();
        float rawY = event.getRawY();
        return rawX >= location[0]
                && rawX <= location[0] + view.getWidth()
                && rawY >= location[1]
                && rawY <= location[1] + view.getHeight();
    }

    private void handleRouteEditMapTouch(@Nullable MotionEvent event) {
        if (event == null || !liveRouteEditEnabled || !liveRouteEditVerticesVisible) {
            routeEditTapCandidate = false;
            return;
        }
        Point mapPoint = toMapLocalPoint(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                suppressRouteMarkerSelectionIndex = -1;
                routeEditTapCandidate = true;
                routeEditTapDownX = mapPoint.x;
                routeEditTapDownY = mapPoint.y;
                break;
            case MotionEvent.ACTION_MOVE:
                if (routeEditTapCandidate) {
                    float deltaX = mapPoint.x - routeEditTapDownX;
                    float deltaY = mapPoint.y - routeEditTapDownY;
                    if ((deltaX * deltaX) + (deltaY * deltaY) > (routeEditTapSlopPx * routeEditTapSlopPx)) {
                        routeEditTapCandidate = false;
                    }
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                routeEditTapCandidate = false;
                break;
            case MotionEvent.ACTION_UP:
                if (!routeEditTapCandidate) {
                    return;
                }
                routeEditTapCandidate = false;
                Point screenPoint = new Point(mapPoint.x, mapPoint.y);
                mainHandler.postDelayed(() -> handleRouteEditTapFromScreen(screenPoint), 24L);
                break;
            default:
                break;
        }
    }

    @NonNull
    private Point toMapLocalPoint(@NonNull MotionEvent event) {
        if (mapView == null) {
            return new Point(Math.round(event.getX()), Math.round(event.getY()));
        }
        int[] location = new int[2];
        mapView.getLocationOnScreen(location);
        return new Point(
                Math.round(event.getRawX() - location[0]),
                Math.round(event.getRawY() - location[1])
        );
    }

    private void handleRouteEditTapFromScreen(@NonNull Point screenPoint) {
        if (!liveRouteEditEnabled || !liveRouteEditVerticesVisible || baiduMap == null) {
            suppressNextRouteEditTap = false;
            return;
        }
        if (suppressNextRouteEditTap) {
            suppressNextRouteEditTap = false;
            return;
        }
        LatLng latLng = baiduMap.getProjection().fromScreenLocation(screenPoint);
        if (latLng == null) {
            return;
        }
        if (selectedEditableRoutePointIndex >= 0) {
            moveSelectedEditableVertexTo(latLng);
        } else {
            insertEditableVertexNearClick(latLng, screenPoint);
        }
    }

    private boolean handleEditableRoutePolylineClick(Polyline polyline) {
        RouteDefinition routeDefinition = viewModel.getSelectedRoute().getValue();
        if (!liveRouteEditEnabled || !canEditSelectedRouteLive(routeDefinition) || routeDefinition == null) {
            return false;
        }
        if (liveRouteEditVerticesVisible) {
            return false;
        }
        suppressNextRouteEditTap = true;
        liveRouteEditVerticesVisible = true;
        selectedEditableRoutePointIndex = -1;
        editableRoutePointIndices.clear();
        editableRoutePointIndices.addAll(resolveEditableRoutePointIndices(routeDefinition.getPoints()));
        drawRoute(routeDefinition, false);
        focusRouteOnMap(buildRouteLatLngs(routeDefinition));
        updateLiveRouteEditHint();
        return true;
    }

    private boolean handleRouteMarkerClick(Marker marker) {
        if (marker == null || marker.getExtraInfo() == null) {
            return false;
        }
        String markerType = marker.getExtraInfo().getString(ROUTE_EDIT_MARKER_TYPE_KEY, "");
        if (!ROUTE_EDIT_MARKER_TYPE_VERTEX.equals(markerType) || !liveRouteEditEnabled || !liveRouteEditVerticesVisible) {
            return false;
        }
        suppressNextRouteEditTap = true;
        int tappedIndex = marker.getExtraInfo().getInt(ROUTE_EDIT_MARKER_INDEX_KEY, -1);
        if (tappedIndex == suppressRouteMarkerSelectionIndex) {
            suppressRouteMarkerSelectionIndex = -1;
            selectedEditableRoutePointIndex = -1;
            updateLiveRouteEditHint();
            return true;
        }
        selectedEditableRoutePointIndex = tappedIndex == selectedEditableRoutePointIndex ? -1 : tappedIndex;
        RouteDefinition routeDefinition = viewModel.getSelectedRoute().getValue();
        if (routeDefinition != null) {
            drawRoute(routeDefinition, false);
        }
        updateLiveRouteEditHint();
        return true;
    }

    private void insertEditableVertexNearClick(@NonNull LatLng latLng, @Nullable Point screenPoint) {
        RouteDefinition routeDefinition = viewModel.getSelectedRoute().getValue();
        if (!canEditSelectedRouteLive(routeDefinition) || routeDefinition == null) {
            return;
        }
        List<RoutePoint> currentPoints = routeDefinition.getPoints();
        if (currentPoints.size() < 2) {
            return;
        }
        List<RoutePoint> updatedPoints;
        int insertIndex;
        ScreenRouteProjection screenProjection = screenPoint == null
                ? null
                : projectScreenPointOntoRoute(screenPoint, currentPoints);
        if (screenProjection != null && screenProjection.distanceToRoutePixels <= routeEditRouteHitSlopPx) {
            insertIndex = screenProjection.segmentStartIndex + 1;
            updatedPoints = new ArrayList<>(currentPoints);
            updatedPoints.add(insertIndex, screenProjection.projectedPoint);
        } else {
            RouteEditUtils.ProjectionResult projectionResult = RouteEditUtils.projectPointOntoRoute(
                    currentPoints,
                    buildMovedRoutePoint(currentPoints.get(0), latLng)
            );
            if (!projectionResult.isValid()
                    || projectionResult.getDistanceToRouteMeters() > ROUTE_INSERT_MAX_DISTANCE_METERS) {
                return;
            }
            updatedPoints = RouteEditUtils.insertPointOnRoute(currentPoints, projectionResult);
            insertIndex = projectionResult.getSegmentStartIndex() + 1;
        }
        if (editableRoutePointIndices.isEmpty()) {
            editableRoutePointIndices.addAll(resolveEditableRoutePointIndices(currentPoints));
        }
        shiftEditableRoutePointIndicesForInsert(insertIndex, updatedPoints.size());
        selectedEditableRoutePointIndex = -1;
        suppressRouteMarkerSelectionIndex = insertIndex;
        RouteDefinition updatedRoute = new RouteDefinition(
                routeDefinition.getId(),
                routeDefinition.getName(),
                routeDefinition.getCreatedAt(),
                System.currentTimeMillis(),
                updatedPoints,
                routeDefinition.getFile(),
                routeDefinition.getShareInfo()
        );
        viewModel.replaceSelectedRoute(updatedRoute);
        updateLiveRouteEditHint();
    }

    private void shiftEditableRoutePointIndicesForInsert(int insertIndex, int updatedPointCount) {
        if (insertIndex < 0 || insertIndex >= updatedPointCount) {
            return;
        }
        List<Integer> shiftedIndices = new ArrayList<>();
        for (int pointIndex : editableRoutePointIndices) {
            int shiftedIndex = pointIndex >= insertIndex ? pointIndex + 1 : pointIndex;
            if (shiftedIndex >= 0 && shiftedIndex < updatedPointCount && !shiftedIndices.contains(shiftedIndex)) {
                shiftedIndices.add(shiftedIndex);
            }
        }
        if (!shiftedIndices.contains(insertIndex)) {
            shiftedIndices.add(insertIndex);
        }
        shiftedIndices.sort(Comparator.naturalOrder());
        editableRoutePointIndices.clear();
        editableRoutePointIndices.addAll(shiftedIndices);
    }

    @Nullable
    private ScreenRouteProjection projectScreenPointOntoRoute(
            @NonNull Point screenPoint,
            @NonNull List<RoutePoint> routePoints
    ) {
        if (baiduMap == null || routePoints.size() < 2) {
            return null;
        }
        ScreenRouteProjection bestProjection = null;
        for (int index = 0; index < routePoints.size() - 1; index++) {
            RoutePoint startPoint = routePoints.get(index);
            RoutePoint endPoint = routePoints.get(index + 1);
            Point startScreenPoint = baiduMap.getProjection().toScreenLocation(
                    new LatLng(startPoint.getBdLatitude(), startPoint.getBdLongitude())
            );
            Point endScreenPoint = baiduMap.getProjection().toScreenLocation(
                    new LatLng(endPoint.getBdLatitude(), endPoint.getBdLongitude())
            );
            if (startScreenPoint == null || endScreenPoint == null) {
                continue;
            }
            SegmentProjection segmentProjection = projectPointOntoScreenSegment(
                    screenPoint,
                    startScreenPoint,
                    endScreenPoint
            );
            if (bestProjection == null
                    || segmentProjection.distancePixels < bestProjection.distanceToRoutePixels) {
                bestProjection = new ScreenRouteProjection(
                        index,
                        interpolateRoutePoint(startPoint, endPoint, segmentProjection.segmentRatio),
                        segmentProjection.distancePixels
                );
            }
        }
        return bestProjection;
    }

    @NonNull
    private SegmentProjection projectPointOntoScreenSegment(
            @NonNull Point target,
            @NonNull Point start,
            @NonNull Point end
    ) {
        double segmentX = end.x - start.x;
        double segmentY = end.y - start.y;
        double segmentLengthSquared = (segmentX * segmentX) + (segmentY * segmentY);
        if (segmentLengthSquared <= 0.000001d) {
            return new SegmentProjection(0d, Math.hypot(target.x - start.x, target.y - start.y));
        }
        double ratio = ((target.x - start.x) * segmentX + (target.y - start.y) * segmentY) / segmentLengthSquared;
        double clampedRatio = Math.max(0d, Math.min(1d, ratio));
        double projectedX = start.x + (segmentX * clampedRatio);
        double projectedY = start.y + (segmentY * clampedRatio);
        return new SegmentProjection(clampedRatio, Math.hypot(target.x - projectedX, target.y - projectedY));
    }

    @NonNull
    private RoutePoint interpolateRoutePoint(
            @NonNull RoutePoint startPoint,
            @NonNull RoutePoint endPoint,
            double ratio
    ) {
        double clampedRatio = Math.max(0d, Math.min(1d, ratio));
        return new RoutePoint(
                lerp(startPoint.getBdLongitude(), endPoint.getBdLongitude(), clampedRatio),
                lerp(startPoint.getBdLatitude(), endPoint.getBdLatitude(), clampedRatio),
                lerp(startPoint.getWgsLongitude(), endPoint.getWgsLongitude(), clampedRatio),
                lerp(startPoint.getWgsLatitude(), endPoint.getWgsLatitude(), clampedRatio),
                lerp(startPoint.getAltitude(), endPoint.getAltitude(), clampedRatio)
        );
    }

    private double lerp(double start, double end, double ratio) {
        return start + ((end - start) * ratio);
    }

    private void moveSelectedEditableVertexTo(@NonNull LatLng latLng) {
        RouteDefinition routeDefinition = viewModel.getSelectedRoute().getValue();
        if (!canEditSelectedRouteLive(routeDefinition) || routeDefinition == null) {
            return;
        }
        List<RoutePoint> currentPoints = routeDefinition.getPoints();
        if (selectedEditableRoutePointIndex < 0 || selectedEditableRoutePointIndex >= currentPoints.size()) {
            return;
        }
        List<RoutePoint> updatedPoints = new ArrayList<>(currentPoints);
        updatedPoints.set(
                selectedEditableRoutePointIndex,
                buildMovedRoutePoint(currentPoints.get(selectedEditableRoutePointIndex), latLng)
        );
        RouteDefinition updatedRoute = new RouteDefinition(
                routeDefinition.getId(),
                routeDefinition.getName(),
                routeDefinition.getCreatedAt(),
                System.currentTimeMillis(),
                updatedPoints,
                routeDefinition.getFile(),
                routeDefinition.getShareInfo()
        );
        viewModel.replaceSelectedRoute(updatedRoute);
        updateLiveRouteEditHint();
    }

    private RoutePoint buildMovedRoutePoint(@NonNull RoutePoint sourcePoint, @NonNull LatLng bdLatLng) {
        double[] wgsCoordinates = MapUtils.bd2wgs(bdLatLng.longitude, bdLatLng.latitude);
        return new RoutePoint(
                bdLatLng.longitude,
                bdLatLng.latitude,
                wgsCoordinates[0],
                wgsCoordinates[1],
                sourcePoint.getAltitude()
        );
    }

    private void drawRoute(RouteDefinition routeDefinition, boolean focusRoute) {
        baiduMap.clear();
        simulationMarker = null;
        List<LatLng> latLngs = buildRouteLatLngs(routeDefinition);
        if (latLngs.size() > 1) {
            OverlayOptions polyline = new PolylineOptions()
                    .width(8)
                    .color(0xAA1565C0)
                    .clickable(
                            liveRouteEditEnabled
                                    && canEditSelectedRouteLive(routeDefinition)
                                    && !liveRouteEditVerticesVisible
                    )
                    .points(latLngs);
            baiduMap.addOverlay(polyline);
        }
        if (liveRouteEditEnabled && liveRouteEditVerticesVisible && canEditSelectedRouteLive(routeDefinition)) {
            renderEditableRouteVertices(routeDefinition);
        }
        syncSimulationMarkerFromCurrentFrame();
        if (focusRoute) {
            focusRouteOnMap(latLngs);
        }
    }

    private void renderEditableRouteVertices(@NonNull RouteDefinition routeDefinition) {
        List<RoutePoint> routePoints = routeDefinition.getPoints();
        if (editableRoutePointIndices.isEmpty()) {
            editableRoutePointIndices.addAll(resolveEditableRoutePointIndices(routePoints));
        }
        for (int pointIndex : editableRoutePointIndices) {
            if (pointIndex < 0 || pointIndex >= routePoints.size()) {
                continue;
            }
            RoutePoint routePoint = routePoints.get(pointIndex);
            MarkerOptions markerOptions = new MarkerOptions()
                    .position(new LatLng(routePoint.getBdLatitude(), routePoint.getBdLongitude()))
                    .icon(pointIndex == selectedEditableRoutePointIndex
                            ? getRouteEditVertexSelectedDescriptor()
                            : getRouteEditVertexDescriptor());
            android.os.Bundle bundle = new android.os.Bundle();
            bundle.putInt(ROUTE_EDIT_MARKER_INDEX_KEY, pointIndex);
            bundle.putString(ROUTE_EDIT_MARKER_TYPE_KEY, ROUTE_EDIT_MARKER_TYPE_VERTEX);
            markerOptions.extraInfo(bundle);
            baiduMap.addOverlay(markerOptions);
        }
    }

    private void showSimulationMarkerAt(RoutePoint point) {
        if (point == null || baiduMap == null) {
            return;
        }
        LatLng latLng = new LatLng(point.getBdLatitude(), point.getBdLongitude());
        if (simulationMarker == null) {
            simulationMarker = (Marker) baiduMap.addOverlay(new MarkerOptions()
                    .position(latLng)
                    .icon(getSimulationProgressDescriptor()));
        } else {
            simulationMarker.setPosition(latLng);
        }
        baiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLng(latLng));
    }

    private void syncSimulationMarkerFromCurrentFrame() {
        com.acooldog.toolbox.route.domain.model.SimulationFrame currentFrame = viewModel.getSimulationFrame().getValue();
        if (currentFrame == null || currentFrame.getPoint() == null) {
            return;
        }
        LatLng latLng = new LatLng(
                currentFrame.getPoint().getBdLatitude(),
                currentFrame.getPoint().getBdLongitude()
        );
        simulationMarker = (Marker) baiduMap.addOverlay(new MarkerOptions()
                .position(latLng)
                .icon(getSimulationProgressDescriptor()));
    }

    @NonNull
    private List<LatLng> buildRouteLatLngs(@NonNull RouteDefinition routeDefinition) {
        return buildRouteLatLngs(routeDefinition.getPoints());
    }

    @NonNull
    private List<LatLng> buildRouteLatLngs(@NonNull List<RoutePoint> routePoints) {
        List<LatLng> latLngs = new ArrayList<>();
        for (RoutePoint routePoint : routePoints) {
            latLngs.add(new LatLng(routePoint.getBdLatitude(), routePoint.getBdLongitude()));
        }
        return latLngs;
    }

    @NonNull
    private List<Integer> resolveEditableRoutePointIndices(@NonNull List<RoutePoint> routePoints) {
        List<Integer> indices = new ArrayList<>();
        int pointCount = routePoints.size();
        if (pointCount <= MAX_EDITABLE_ROUTE_VERTICES) {
            for (int index = 0; index < pointCount; index++) {
                indices.add(index);
            }
            return indices;
        }
        double step = (pointCount - 1d) / (MAX_EDITABLE_ROUTE_VERTICES - 1d);
        for (int index = 0; index < MAX_EDITABLE_ROUTE_VERTICES; index++) {
            int pointIndex = index == MAX_EDITABLE_ROUTE_VERTICES - 1
                    ? pointCount - 1
                    : (int) Math.round(index * step);
            if (!indices.contains(pointIndex)) {
                indices.add(pointIndex);
            }
        }
        return indices;
    }

    private void focusRouteOnMap(@NonNull List<LatLng> latLngs) {
        if (latLngs.isEmpty() || mapView == null || baiduMap == null) {
            return;
        }
        mapView.post(() -> {
            if (latLngs.size() == 1) {
                baiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLngZoom(latLngs.get(0), 18f));
                return;
            }
            LatLngBounds.Builder builder = new LatLngBounds.Builder();
            for (LatLng latLng : latLngs) {
                builder.include(latLng);
            }
            int horizontalPadding = Math.round(dp(48f));
            int topPadding = Math.round(dp(48f));
            int bottomPadding = panelCollapsed ? Math.round(dp(120f)) : Math.round(dp(260f));
            MapStatusUpdate update = MapStatusUpdateFactory.newLatLngBounds(
                    builder.build(),
                    horizontalPadding,
                    topPadding,
                    horizontalPadding,
                    bottomPadding
            );
            baiduMap.animateMapStatus(update);
        });
    }

    private void updateLiveRouteEditHint() {
        RouteDefinition routeDefinition = viewModel.getSelectedRoute().getValue();
        if (!liveRouteEditEnabled) {
            panelState.setEditHint(getString(R.string.route_live_edit_hint_disabled));
            return;
        }
        if (routeDefinition == null) {
            panelState.setEditHint(getString(R.string.route_live_edit_hint_need_route));
            return;
        }
        if (!canEditSelectedRouteLive(routeDefinition)) {
            panelState.setEditHint(getString(R.string.route_live_edit_not_supported));
            return;
        }
        if (!liveRouteEditVerticesVisible) {
            panelState.setEditHint(getString(R.string.route_live_edit_hint_tap_route));
            return;
        }
        if (selectedEditableRoutePointIndex < 0) {
            panelState.setEditHint(getString(R.string.route_live_edit_hint_pick_vertex_or_add));
            return;
        }
        panelState.setEditHint(getString(
                R.string.route_live_edit_hint_move_vertex_click,
                selectedEditableRoutePointIndex + 1
        ));
    }

    @NonNull
    private RouteDefinition cloneRouteDefinition(@NonNull RouteDefinition routeDefinition) {
        return new RouteDefinition(
                routeDefinition.getId(),
                routeDefinition.getName(),
                routeDefinition.getCreatedAt(),
                routeDefinition.getUpdatedAt(),
                new ArrayList<>(routeDefinition.getPoints()),
                routeDefinition.getFile(),
                routeDefinition.getShareInfo()
        );
    }

    private void updatePrivacyMask(@Nullable RouteDefinition routeDefinition) {
        boolean shouldMask = routeDefinition != null && routeDefinition.shouldMaskMapForSimulation();
        privacyMaskPanel.setVisibility(shouldMask ? View.VISIBLE : View.GONE);
    }

    private String buildRouteLabel(RouteDefinition routeDefinition) {
        if (routeDefinition == null) {
            return "";
        }
        if (routeDefinition.shouldMaskMapForSimulation()) {
            return getString(R.string.route_label_shared_private, routeDefinition.getName());
        }
        if (routeDefinition.isDownloadedFromShared()) {
            return getString(R.string.route_label_shared_downloaded, routeDefinition.getName());
        }
        if (routeDefinition.isSharedRoute()) {
            return getString(R.string.route_label_shared_uploaded, routeDefinition.getName());
        }
        return routeDefinition.getName();
    }

    private String buildDetailedToast(int prefixResId, Exception exception) {
        String detail = exception == null || exception.getMessage() == null ? "" : exception.getMessage().trim();
        if (detail.isEmpty()) {
            return getString(prefixResId);
        }
        return getString(prefixResId) + " " + detail;
    }

    private RouteSimulationConfig.Mode getSelectedSimulationMode() {
        return panelState.getMode() == 1
                ? RouteSimulationConfig.Mode.CADENCE
                : RouteSimulationConfig.Mode.SPEED;
    }

    private void updateSimulationModeViews(RouteSimulationConfig.Mode mode) {
        boolean cadenceMode = mode == RouteSimulationConfig.Mode.CADENCE;
        panelState.setLinkEnabled(!cadenceMode);
        if (cadenceMode && realRunLinkRunning) {
            stopLinkedSimulationState();
            viewModel.pauseSimulation();
            renderToggleButtonState();
        }
    }

    private void handleSimulationConfigInputChanged() {
        if (restoringSimulationPrefs) {
            return;
        }
        persistSimulationPrefs();
        applySimulationConfigHotIfPossible();
        renderToggleButtonState();
    }

    private void applySimulationConfigHotIfPossible() {
        if (viewModel == null || !viewModel.hasActiveSimulation()) {
            return;
        }
        boolean running = Boolean.TRUE.equals(viewModel.isRunning().getValue());
        if (!running && !viewModel.hasResumableSimulationForSelectedRoute()) {
            return;
        }
        try {
            viewModel.updateSimulationConfig(buildSimulationConfig((RouteSimulationConfig.Mode) null));
            renderToggleButtonState();
        } catch (IllegalArgumentException ignored) {
            // Ignore transient invalid values while the user is typing.
        }
    }

    private void renderToggleButtonState() {
        if (viewModel == null) {
            return;
        }
        boolean running = Boolean.TRUE.equals(viewModel.isRunning().getValue());
        boolean resumable = viewModel.hasResumableSimulationForSelectedRoute();
        if (running) {
            panelState.setToggleLabelRes(R.string.route_stop_button);
        } else if (resumable) {
            panelState.setToggleLabelRes(R.string.route_resume_button);
        } else {
            panelState.setToggleLabelRes(R.string.route_start_button);
        }
    }

    private void restoreSimulationPrefs() {
        restoringSimulationPrefs = true;
        String routeMode = prefsStore.getRouteMode();
        panelState.setMode(SimulationPrefsStore.ROUTE_MODE_CADENCE.equals(routeMode) ? 1 : 0);
        panelState.setSpeedText(prefsStore.getRouteSpeed());
        panelState.setCadenceText(prefsStore.getRouteCadence());
        panelState.setLoopText(prefsStore.getRouteLoopCount());
        panelState.setSpeedFloat(prefsStore.isRouteSpeedFloat());
        updateSimulationModeViews(getSelectedSimulationMode());
        restoringSimulationPrefs = false;
    }

    private void persistSimulationPrefs() {
        if (prefsStore == null || panelState == null) {
            return;
        }
        RouteDefinition selectedRoute = viewModel.getSelectedRoute().getValue();
        prefsStore.saveRouteConfig(
                getSelectedSimulationMode() == RouteSimulationConfig.Mode.CADENCE
                        ? SimulationPrefsStore.ROUTE_MODE_CADENCE
                        : SimulationPrefsStore.ROUTE_MODE_SPEED,
                panelState.getSpeedText(),
                panelState.getCadenceText(),
                panelState.getLoopText(),
                panelState.getSpeedFloat(),
                selectedRoute == null ? "" : selectedRoute.getId(),
                prefsStore.getRouteLinkRatioNumerator()
        );
    }

    private double parseSimulationValue(String rawInput) {
        String raw = rawInput == null ? "" : rawInput.trim();
        if (TextUtils.isEmpty(raw)) {
            throw new IllegalArgumentException("simulation value is required");
        }
        double value = Double.parseDouble(raw);
        if (value <= 0d) {
            throw new IllegalArgumentException("simulation value must be positive");
        }
        return value;
    }

    private int parseLoopCount(String rawInput) {
        String raw = rawInput == null ? "" : rawInput.trim();
        if (TextUtils.isEmpty(raw)) {
            throw new IllegalArgumentException("loop count is required");
        }
        int value = Integer.parseInt(raw);
        if (value <= 0) {
            throw new IllegalArgumentException("loop count must be positive");
        }
        return value;
    }

    private RouteSimulationConfig buildSimulationConfig(@Nullable RouteSimulationConfig.Mode modeOverride) {
        try {
            RouteSimulationConfig.Mode simulationMode = modeOverride == null ? getSelectedSimulationMode() : modeOverride;
            double speed = simulationMode == RouteSimulationConfig.Mode.SPEED
                    ? parseSimulationValue(panelState.getSpeedText())
                    : 0d;
            double cadence = simulationMode == RouteSimulationConfig.Mode.CADENCE
                    ? parseSimulationValue(panelState.getCadenceText())
                    : 0d;
            int loopCount = parseLoopCount(panelState.getLoopText());
            boolean dynamicIntensityEnabled = panelState.getSpeedFloat();
            double intensityVariationRange = dynamicIntensityEnabled
                    ? parsePositiveDouble(
                            prefsStore.getRouteIntensityVariationRange(),
                            getString(R.string.route_dynamic_intensity_range_invalid)
                    )
                    : 0d;
            double intensityVariationFrequency = dynamicIntensityEnabled
                    ? prefsStore.getRouteIntensityVariationFrequency()
                    : 0d;
            boolean naturalPathVariationEnabled = prefsStore.isRouteNaturalPathVariationEnabled();
            double pathVariationAmplitude = naturalPathVariationEnabled
                    ? parsePositiveDouble(
                            prefsStore.getRoutePathVariationAmplitude(),
                            getString(R.string.route_path_variation_invalid)
                    )
                    : 0d;
            boolean naturalAltitudeVariationEnabled = prefsStore.isRouteNaturalAltitudeVariationEnabled();
            double altitudeBaseMeters = naturalAltitudeVariationEnabled
                    ? parseNonNegativeDouble(
                            prefsStore.getRouteAltitudeBaseMeters(),
                            getString(R.string.route_altitude_base_invalid)
                    )
                    : RouteSimulationConfig.DEFAULT_ALTITUDE_BASE_METERS;
            double altitudeVariationRange = naturalAltitudeVariationEnabled
                    ? parseNonNegativeDouble(
                            prefsStore.getRouteAltitudeVariationRange(),
                            getString(R.string.route_altitude_variation_range_invalid)
                    )
                    : 0d;
            double altitudeVariationHeightCentimeters = naturalAltitudeVariationEnabled
                    ? parseNonNegativeDouble(
                            prefsStore.getRouteAltitudeVariationHeightCm(),
                            getString(R.string.route_altitude_variation_height_invalid)
                    )
                    : 0d;
            double altitudeVariationProbability = naturalAltitudeVariationEnabled
                    ? prefsStore.getRouteAltitudeVariationProbability()
                    : 0d;
            double linkRatioNumerator = parsePositiveDouble(
                    prefsStore.getRouteLinkRatioNumerator(),
                    getString(R.string.route_link_invalid_ratio)
            );
            double stepsPerMeter = parsePositiveDouble(
                    prefsStore.getRouteStepsPerMeter(),
                    getString(R.string.route_link_steps_per_meter_invalid)
            );
            return new RouteSimulationConfig(
                    simulationMode,
                    speed,
                    cadence,
                    loopCount,
                    dynamicIntensityEnabled,
                    intensityVariationRange,
                    intensityVariationFrequency,
                    naturalPathVariationEnabled,
                    pathVariationAmplitude,
                    naturalAltitudeVariationEnabled,
                    altitudeBaseMeters,
                    altitudeVariationRange,
                    altitudeVariationHeightCentimeters,
                    altitudeVariationProbability,
                    linkRatioNumerator,
                    stepsPerMeter,
                    1000L
            );
        } catch (IllegalArgumentException exception) {
            if (isDetailedSimulationConfigError(exception.getMessage())) {
                throw exception;
            }
            throw new IllegalArgumentException(getString(R.string.route_simulation_invalid));
        }
    }

    private boolean isDetailedSimulationConfigError(@Nullable String message) {
        return TextUtils.equals(message, getString(R.string.route_dynamic_intensity_range_invalid))
                || TextUtils.equals(message, getString(R.string.route_path_variation_invalid))
                || TextUtils.equals(message, getString(R.string.route_altitude_variation_range_invalid))
                || TextUtils.equals(message, getString(R.string.route_altitude_variation_height_invalid));
    }

    private void toggleRealRunLink() {
        if (realRunLinkRunning) {
            stopLinkedSimulationState();
            viewModel.pauseSimulation();
            renderToggleButtonState();
            GoUtils.DisplayToast(this, getString(R.string.route_link_stopped));
            return;
        }
        Boolean running = viewModel.isRunning().getValue();
        if (running != null && running) {
            GoUtils.DisplayToast(this, "请先停止当前模拟");
            return;
        }
        if (getSelectedSimulationMode() != RouteSimulationConfig.Mode.SPEED) {
            GoUtils.DisplayToast(this, getString(R.string.route_link_mode_speed_only));
            return;
        }
        RouteDefinition routeDefinition = viewModel.getSelectedRoute().getValue();
        if (routeDefinition == null) {
            GoUtils.DisplayToast(this, "请先选择路线");
            return;
        }
        if (!ensureSimulationReady()) {
            return;
        }
        try {
            RouteSimulationConfig config = buildSimulationConfig(RouteSimulationConfig.Mode.SPEED);
            double ratioNumerator = config.getLinkRatioNumerator();
            boolean resumeCurrentRoute = viewModel.hasResumableSimulationForSelectedRoute();
            RoutePoint seedPoint = resolveSimulationSeedPoint(routeDefinition, resumeCurrentRoute);
            ensureServiceStarted(routeDefinition, seedPoint);
            viewModel.startLinkedSimulation(config, new ServiceGateway());
            showSimulationMarkerAt(seedPoint);
            pendingLinkedDistanceMeters = 0d;
            initialStepCounterValue = -1f;
            lastStepCounterValue = -1f;
            realRunLinkRunning = true;
            panelState.setLinkLabelRes(R.string.route_link_stop_button);
            requestActivityRecognitionAndStart(ratioNumerator);
        } catch (IllegalArgumentException exception) {
            GoUtils.DisplayToast(this, exception.getMessage());
        } catch (Exception exception) {
            stopLinkedSimulationState();
            GoUtils.DisplayToast(this, buildDetailedToast(R.string.route_simulation_start_failed, exception));
        }
    }

    private void requestActivityRecognitionAndStart(double ratioNumerator) {
        pendingLinkedDistanceMeters = resolveLinkedActualDistanceMeters(ratioNumerator);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            beginRealRunLink();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            beginRealRunLink();
            return;
        }
        pendingRealRunLinkStart = true;
        activityRecognitionPermissionLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION);
    }

    private void beginRealRunLink() {
        if (!registerRealRunSensorListener()) {
            stopLinkedSimulationState();
            viewModel.stopSimulation();
            GoUtils.DisplayToast(this, getString(R.string.route_link_sensor_unavailable));
            return;
        }
        mysteryRuntimeController.onSimulationStarting(viewModel.getSelectedRoute().getValue());
        dispatchPendingSimulationNfcPayloadIfNeeded();
        GoUtils.DisplayToast(this, getString(R.string.route_link_started));
    }

    private boolean registerRealRunSensorListener() {
        if (sensorManager == null) {
            return false;
        }
        stopRealRunSensorListener();
        if (stepDetectorSensor != null) {
            return sensorManager.registerListener(stepSensorListener, stepDetectorSensor, SensorManager.SENSOR_DELAY_GAME);
        }
        if (stepCounterSensor != null) {
            return sensorManager.registerListener(stepSensorListener, stepCounterSensor, SensorManager.SENSOR_DELAY_GAME);
        }
        return false;
    }

    private void stopRealRunSensorListener() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(stepSensorListener);
        }
    }

    private void stopLinkedSimulationState() {
        pendingRealRunLinkStart = false;
        realRunLinkRunning = false;
        initialStepCounterValue = -1f;
        lastStepCounterValue = -1f;
        pendingLinkedDistanceMeters = 0d;
        stopRealRunSensorListener();
        panelState.setLinkLabelRes(R.string.route_link_start_button);
    }

    private void handleStepCounterEvent(SensorEvent event) {
        if (event.values == null || event.values.length == 0) {
            return;
        }
        float currentValue = event.values[0];
        if (initialStepCounterValue < 0f) {
            initialStepCounterValue = currentValue;
            lastStepCounterValue = currentValue;
            return;
        }
        if (lastStepCounterValue < 0f) {
            lastStepCounterValue = currentValue;
            return;
        }
        int steps = Math.max(0, Math.round(currentValue - lastStepCounterValue));
        lastStepCounterValue = currentValue;
        if (steps > 0) {
            consumeDetectedSteps(steps);
        }
    }

    private void consumeDetectedSteps(int steps) {
        if (!realRunLinkRunning || steps <= 0) {
            return;
        }
        double stepsPerMeter = parsePositiveDouble(
                prefsStore.getRouteStepsPerMeter(),
                getString(R.string.route_link_steps_per_meter_invalid)
        );
        pendingLinkedDistanceMeters += steps / stepsPerMeter;
        XLog.d("RouteRunActivity: linked sensor steps=" + steps
                + ", stepsPerMeter=" + stepsPerMeter
                + ", accumulatedDistance=" + pendingLinkedDistanceMeters);
        while (pendingLinkedDistanceMeters >= 0d && realRunLinkRunning) {
            double thresholdMeters = resolveLinkedActualDistanceMeters(parsePositiveDouble(
                    prefsStore.getRouteLinkRatioNumerator(),
                    getString(R.string.route_link_invalid_ratio)
            ));
            if (pendingLinkedDistanceMeters < thresholdMeters) {
                break;
            }
            pendingLinkedDistanceMeters -= thresholdMeters;
            advanceLinkedSimulationOnUiThread(thresholdMeters);
            break;
        }
    }

    private void advanceLinkedSimulationOnUiThread(double thresholdMeters) {
        runOnUiThread(() -> {
            if (!realRunLinkRunning) {
                return;
            }
            com.acooldog.toolbox.route.domain.model.SimulationFrame frame = viewModel.advanceSimulationOnceAndGetFrame();
            if (frame != null) {
                showSimulationMarkerAt(frame.getPoint());
                XLog.d("RouteRunActivity: linked advance triggered, thresholdMeters=" + thresholdMeters
                        + ", remainingDistance=" + pendingLinkedDistanceMeters
                        + ", point=" + frame.getPoint().getBdLatitude() + "," + frame.getPoint().getBdLongitude());
            }
            if (frame == null || frame.isFinished()) {
                stopLinkedSimulationState();
            }
        });
    }

    private double resolveLinkedActualDistanceMeters(double ratioNumerator) {
        double speedValue = parseSimulationValue(panelState.getSpeedText());
        double denominator = parseSimulationValue(panelState.getSpeedText());
        return ratioNumerator * (speedValue / denominator);
    }

    private String resolveReminderToneTitle() {
        String savedTitle = prefsStore.getRouteReminderToneTitle();
        return TextUtils.isEmpty(savedTitle) ? getString(R.string.route_link_ringtone_default) : savedTitle;
    }

    private void showSimulationSettingsDialog() {
        SimulationDraft draft = new SimulationDraft(prefsStore, panelState, resolveReminderToneTitle());
        String uri = prefsStore.getRouteReminderToneUri();
        if (!TextUtils.isEmpty(uri)) {
            try { draft.setToneUri(Uri.parse(uri)); } catch (Exception ignored) { }
        }
        draft.show(this, () -> viewModel.getRoutes().getValue(), () -> saveSimulationSettings(draft),
                () -> showReminderTonePickerDialog(draft), () -> promptUploadSimulationSettings(draft),
                () -> loadSharedSimulationSettings(draft), this::stopReminderFeedback);
    }

    private boolean saveSimulationSettings(SimulationDraft d) {
        try {
            String ratio = requireNonEmpty(d.getRatio(), getString(R.string.route_link_invalid_ratio));
            String steps = requireNonEmpty(d.getSteps(), getString(R.string.route_link_steps_per_meter_invalid));
            parsePositiveDouble(ratio, getString(R.string.route_link_invalid_ratio));
            parsePositiveDouble(steps, getString(R.string.route_link_steps_per_meter_invalid));
            int loop = parseLoopCount(d.getLoops());
            String intensity = resolveNumericSetting(d.getIntensity(), prefsStore.getRouteIntensityVariationRange(),
                    getString(R.string.route_dynamic_intensity_range_invalid));
            String amplitude = resolveNumericSetting(d.getAmplitude(), prefsStore.getRoutePathVariationAmplitude(),
                    getString(R.string.route_path_variation_invalid));
            String altitudeBase = resolveNonNegativeSetting(d.getBase(), prefsStore.getRouteAltitudeBaseMeters(),
                    getString(R.string.route_altitude_base_invalid));
            String altitudeRange = resolveNonNegativeSetting(d.getRange(), prefsStore.getRouteAltitudeVariationRange(),
                    getString(R.string.route_altitude_variation_range_invalid));
            String altitudeHeight = resolveNonNegativeSetting(d.getHeight(), prefsStore.getRouteAltitudeVariationHeightCm(),
                    getString(R.string.route_altitude_variation_height_invalid));
            if (d.getFloating() && !Settings.canDrawOverlays(getApplicationContext())) {
                GoUtils.showEnableFloatWindowDialog(this);
                return false;
            }
            double speed = d.getMode() == 0 ? parsePositiveDouble(d.getSpeed(), getString(R.string.route_link_invalid_speed)) : 0d;
            double cadence = d.getMode() == 1 ? parsePositiveDouble(d.getCadence(), getString(R.string.route_link_invalid_cadence)) : 0d;
            RouteSimulationConfig config = new RouteSimulationConfig(
                    d.getMode() == 1 ? RouteSimulationConfig.Mode.CADENCE : RouteSimulationConfig.Mode.SPEED,
                    speed, cadence, loop, d.getDynamic(), parsePositiveDouble(intensity, getString(R.string.route_dynamic_intensity_range_invalid)),
                    d.getFrequency() / 100d, d.getPath(), parsePositiveDouble(amplitude, getString(R.string.route_path_variation_invalid)),
                    d.getAltitude(), parseNonNegativeDouble(altitudeBase, getString(R.string.route_altitude_base_invalid)),
                    parseNonNegativeDouble(altitudeRange, getString(R.string.route_altitude_variation_range_invalid)),
                    parseNonNegativeDouble(altitudeHeight, getString(R.string.route_altitude_variation_height_invalid)),
                    d.getProbability() / 100d, parsePositiveDouble(ratio, getString(R.string.route_link_invalid_ratio)),
                    parsePositiveDouble(steps, getString(R.string.route_link_steps_per_meter_invalid)), 1000L);

            panelState.setMode(d.getMode());
            panelState.setSpeedText(d.getSpeed().trim());
            panelState.setCadenceText(d.getCadence().trim());
            panelState.setLoopText(String.valueOf(loop));
            panelState.setSpeedFloat(d.getDynamic());
            prefsStore.saveRouteStepsPerMeter(steps);
            prefsStore.saveRouteIntensityVariationSettings(intensity, d.getFrequency() / 100f);
            prefsStore.saveRoutePathVariationSettings(d.getPath(), amplitude);
            prefsStore.saveRouteAltitudeVariationSettings(d.getAltitude(), altitudeBase, altitudeRange,
                    altitudeHeight, d.getProbability() / 100f);
            prefsStore.saveRouteFloatingWindowSettings(d.getFloating(), d.getScale() / 100f, d.getSize());
            prefsStore.saveNmeaSettings(d.getSatellites(), d.getQuality(), d.getHdop() / 10f,
                    d.getInterval() * 100, d.getNetwork());
            persistSimulationPrefsWithRatio(ratio);
            prefsStore.saveRouteReminderTone(d.getToneUri() == null ? "" : d.getToneUri().toString(), d.getToneTitle());
            mysteryRuntimeController.onConfigUpdated(MysteryPrefsBridge.save(prefsStore, d.getMystery()));
            applySimulationConfigHotIfPossible();
            if (serviceBinder != null) serviceBinder.reloadSimulationSettings();
            refreshFloatingWindowSizeFromPrefs();
            if (!d.getFloating()) hideFloatingWindow();
            renderToggleButtonState();
            return true;
        } catch (IllegalArgumentException exception) {
            GoUtils.DisplayToast(this, exception.getMessage());
            return false;
        } catch (Exception exception) {
            GoUtils.DisplayToast(this, getString(R.string.route_link_settings_save_failed));
            return false;
        }
    }

    private void promptUploadSimulationSettings(SimulationDraft draft) {
        RouteDialogs.input(this, R.string.route_settings_upload_title, null, R.string.route_settings_upload_button,
                RouteDialogs.Field.NAME, "", null, R.string.route_settings_upload_hint, (name, extra, checked) -> {
                    uploadSimulationSettings(name, draft);
                    return true;
                });
    }

    private void uploadSimulationSettings(String name, SimulationDraft d) {
        if (!GoUtils.isNetworkAvailable(this)) {
            GoUtils.DisplayToast(this, getString(R.string.app_error_network));
            return;
        }
        try {
            RouteSimulationConfig config = buildSimulationConfig(d);
            String token = new InternalAuthStore(getApplicationContext()).getToken();
            ioExecutor.execute(() -> {
                try {
                    ShareModule.from(getApplicationContext()).shareApiClient().uploadSharedSimulationConfig(name, config, token);
                    runOnUiThread(() -> GoUtils.DisplayToast(this, getString(R.string.route_settings_upload_success)));
                } catch (Exception exception) {
                    runOnUiThread(() -> GoUtils.DisplayToast(this, buildDetailedToast(R.string.route_settings_upload_failed, exception)));
                }
            });
        } catch (IllegalArgumentException exception) {
            GoUtils.DisplayToast(this, exception.getMessage());
        }
    }

    private RouteSimulationConfig buildSimulationConfig(SimulationDraft d) {
        String ratio = requireNonEmpty(d.getRatio(), getString(R.string.route_link_invalid_ratio));
        String steps = requireNonEmpty(d.getSteps(), getString(R.string.route_link_steps_per_meter_invalid));
        return new RouteSimulationConfig(d.getMode() == 1 ? RouteSimulationConfig.Mode.CADENCE : RouteSimulationConfig.Mode.SPEED,
                d.getMode() == 0 ? parsePositiveDouble(d.getSpeed(), getString(R.string.route_link_invalid_speed)) : 0d,
                d.getMode() == 1 ? parsePositiveDouble(d.getCadence(), getString(R.string.route_link_invalid_cadence)) : 0d,
                parseLoopCount(d.getLoops()), d.getDynamic(),
                parsePositiveDouble(d.getIntensity(), getString(R.string.route_dynamic_intensity_range_invalid)),
                d.getFrequency() / 100d, d.getPath(),
                parsePositiveDouble(d.getAmplitude(), getString(R.string.route_path_variation_invalid)), d.getAltitude(),
                parseNonNegativeDouble(d.getBase(), getString(R.string.route_altitude_base_invalid)),
                parseNonNegativeDouble(d.getRange(), getString(R.string.route_altitude_variation_range_invalid)),
                parseNonNegativeDouble(d.getHeight(), getString(R.string.route_altitude_variation_height_invalid)),
                d.getProbability() / 100d, parsePositiveDouble(ratio, getString(R.string.route_link_invalid_ratio)),
                parsePositiveDouble(steps, getString(R.string.route_link_steps_per_meter_invalid)), 1000L);
    }



    private void loadSharedSimulationSettings(SimulationDraft draft) {
        if (!GoUtils.isNetworkAvailable(this)) {
            GoUtils.DisplayToast(this, getString(R.string.app_error_network));
            return;
        }
        draft.setScanning(true);
        draft.setScanProgress(0f);
        ioExecutor.execute(() -> {
            try {
                List<SharedSimulationConfigEntry> items = ShareModule.from(getApplicationContext())
                        .shareApiClient().getSharedSimulationConfigs("");
                runOnUiThread(() -> {
                    draft.setScanning(false);
                    showSharedSimulationConfigPicker(items, draft);
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    draft.setScanning(false);
                    GoUtils.DisplayToast(this, buildDetailedToast(R.string.route_settings_download_failed, exception));
                });
            }
        });
    }

    private void showSharedSimulationConfigPicker(List<SharedSimulationConfigEntry> entries, SimulationDraft draft) {
        if (entries == null || entries.isEmpty()) {
            GoUtils.DisplayToast(this, getString(R.string.route_settings_download_empty));
            return;
        }
        List<SearchableSimulationConfigItem> items = buildSimulationConfigItems(entries);
        List<String> labels = new ArrayList<>();
        for (SearchableSimulationConfigItem item : items) labels.add(item.displayText);
        RouteDialogs.pick(this, R.string.route_settings_download_title, labels,
                index -> applySharedSimulationConfig(items.get(index).entry, draft));
    }

    private void applySharedSimulationConfig(SharedSimulationConfigEntry entry, SimulationDraft d) {
        if (entry == null) return;
        d.setMode("cadence".equalsIgnoreCase(entry.getMode()) ? 1 : 0);
        d.setSpeed(trimDouble(entry.getSpeed()));
        d.setCadence(trimDouble(entry.getCadence()));
        d.setLoops(String.valueOf(entry.getLoopCount()));
        d.setDynamic(entry.isDynamicIntensityEnabled());
        d.setIntensity(trimDouble(entry.getIntensityVariationRange()));
        d.setFrequency((int) Math.round(entry.getIntensityVariationFrequency() * 100d));
        d.setPath(entry.isNaturalPathVariationEnabled());
        d.setAmplitude(trimDouble(entry.getPathVariationAmplitude()));
        d.setAltitude(entry.isNaturalAltitudeVariationEnabled());
        d.setBase(trimDouble(entry.getAltitudeBaseMeters()));
        d.setRange(trimDouble(entry.getAltitudeVariationRange()));
        d.setHeight(trimDouble(entry.getAltitudeVariationHeightCentimeters()));
        d.setProbability((int) Math.round(entry.getAltitudeVariationProbability() * 100d));
        d.setRatio(trimDouble(entry.getLinkRatioNumerator()));
        d.setSteps(trimDouble(entry.getStepsPerMeter()));
        GoUtils.DisplayToast(this, getString(R.string.route_settings_apply_success));
    }

    private String trimDouble(double value) {
        if (Math.abs(value - Math.round(value)) < 0.000001d) {
            return String.valueOf(Math.round(value));
        }
        return String.format(Locale.getDefault(), "%.2f", value).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    private void persistSimulationPrefsWithRatio(String ratioNumerator) {
        RouteDefinition selectedRoute = viewModel.getSelectedRoute().getValue();
        prefsStore.saveRouteConfig(
                getSelectedSimulationMode() == RouteSimulationConfig.Mode.CADENCE
                        ? SimulationPrefsStore.ROUTE_MODE_CADENCE
                        : SimulationPrefsStore.ROUTE_MODE_SPEED,
                panelState.getSpeedText(),
                panelState.getCadenceText(),
                panelState.getLoopText(),
                panelState.getSpeedFloat(),
                selectedRoute == null ? "" : selectedRoute.getId(),
                ratioNumerator
        );
    }

    private String requireNonEmpty(@Nullable EditText input, String errorMessage) {
        if (input == null || input.getText() == null) {
            throw new IllegalArgumentException(errorMessage);
        }
        String raw = input.getText().toString().trim();
        if (TextUtils.isEmpty(raw)) {
            throw new IllegalArgumentException(errorMessage);
        }
        return raw;
    }

    private String requireNonEmpty(@Nullable String input, String errorMessage) {
        String raw = input == null ? "" : input.trim();
        if (TextUtils.isEmpty(raw)) {
            throw new IllegalArgumentException(errorMessage);
        }
        return raw;
    }

    private double parsePositiveDouble(String raw, String errorMessage) {
        try {
            double value = Double.parseDouble(raw);
            if (value <= 0d) {
                throw new IllegalArgumentException(errorMessage);
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(errorMessage);
        }
    }

    private double parseNonNegativeDouble(String raw, String errorMessage) {
        try {
            double value = Double.parseDouble(raw);
            if (value < 0d) {
                throw new IllegalArgumentException(errorMessage);
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(errorMessage);
        }
    }

    private String resolveNumericSetting(@Nullable String input, String fallback, String errorMessage) {
        String raw = input == null ? "" : input.trim();
        String resolved = TextUtils.isEmpty(raw) ? fallback : raw;
        parsePositiveDouble(resolved, errorMessage);
        return resolved;
    }

    private String resolveNumericSetting(@Nullable EditText input, String fallback, String errorMessage) {
        if (input == null || input.getText() == null) {
            return fallback;
        }
        String raw = input.getText().toString().trim();
        String resolved = TextUtils.isEmpty(raw) ? fallback : raw;
        parsePositiveDouble(resolved, errorMessage);
        return resolved;
    }

    private String resolveNonNegativeSetting(@Nullable String input, String fallback, String errorMessage) {
        String raw = input == null ? "" : input.trim();
        String resolved = TextUtils.isEmpty(raw) ? fallback : raw;
        parseNonNegativeDouble(resolved, errorMessage);
        return resolved;
    }

    private String resolveNonNegativeSetting(@Nullable EditText input, String fallback, String errorMessage) {
        if (input == null || input.getText() == null) {
            return fallback;
        }
        String raw = input.getText().toString().trim();
        String resolved = TextUtils.isEmpty(raw) ? fallback : raw;
        parseNonNegativeDouble(resolved, errorMessage);
        return resolved;
    }

    private void updateIntensityFrequencyValue(int progress) {
        if (settingsIntensityFrequencyValueView == null) {
            return;
        }
        settingsIntensityFrequencyValueView.setText(
                getString(R.string.route_dynamic_intensity_frequency_value, progress / 100f)
        );
    }

    private void updateSatelliteValue(int progress) {
        if (settingsSatelliteValueView == null) {
            return;
        }
        int satelliteCount = Math.max(
                SimulationPrefsStore.MIN_NMEA_SATELLITE_COUNT,
                Math.min(SimulationPrefsStore.MAX_NMEA_SATELLITE_COUNT, progress + 1)
        );
        settingsSatelliteValueView.setText(getString(R.string.route_nmea_satellite_value, satelliteCount));
    }

    private void updateHdopValue(int progress) {
        if (settingsHdopValueView == null) {
            return;
        }
        settingsHdopValueView.setText(getString(R.string.route_nmea_hdop_value, hdopProgressToValue(progress)));
    }

    private void updateUpdateIntervalValue(int progress) {
        if (settingsUpdateIntervalValueView == null) {
            return;
        }
        settingsUpdateIntervalValueView.setText(
                getString(R.string.route_nmea_update_interval_value, updateIntervalProgressToValue(progress))
        );
    }

    private float hdopProgressToValue(int progress) {
        float value = progress / 10f;
        return Math.max(
                SimulationPrefsStore.MIN_NMEA_HDOP,
                Math.min(SimulationPrefsStore.MAX_NMEA_HDOP, value)
        );
    }

    private int updateIntervalProgressToValue(int progress) {
        int value = (progress + 1) * 100;
        return Math.max(
                SimulationPrefsStore.MIN_LOCATION_UPDATE_INTERVAL_MS,
                Math.min(SimulationPrefsStore.MAX_LOCATION_UPDATE_INTERVAL_MS, value)
        );
    }

    private int updateIntervalToProgress(int updateIntervalMillis) {
        int clamped = Math.max(
                SimulationPrefsStore.MIN_LOCATION_UPDATE_INTERVAL_MS,
                Math.min(SimulationPrefsStore.MAX_LOCATION_UPDATE_INTERVAL_MS, updateIntervalMillis)
        );
        return (clamped / 100) - 1;
    }

    private int signalQualityToButtonId(int signalQuality) {
        if (signalQuality == SimulationPrefsStore.MIN_NMEA_SIGNAL_QUALITY) {
            return R.id.rb_dialog_signal_weak;
        }
        if (signalQuality == SimulationPrefsStore.DEFAULT_NMEA_SIGNAL_QUALITY) {
            return R.id.rb_dialog_signal_strong;
        }
        return R.id.rb_dialog_signal_medium;
    }

    private int selectedSignalQuality() {
        if (settingsSignalQualityGroup == null) {
            return prefsStore.getNmeaSignalQuality();
        }
        int checkedId = settingsSignalQualityGroup.getCheckedRadioButtonId();
        if (checkedId == R.id.rb_dialog_signal_weak) {
            return SimulationPrefsStore.MIN_NMEA_SIGNAL_QUALITY;
        }
        if (checkedId == R.id.rb_dialog_signal_medium) {
            return 1;
        }
        return SimulationPrefsStore.DEFAULT_NMEA_SIGNAL_QUALITY;
    }

    private void updateAltitudeProbabilityValue(int progress) {
        if (settingsAltitudeProbabilityValueView == null) {
            return;
        }
        settingsAltitudeProbabilityValueView.setText(
                getString(R.string.route_altitude_variation_probability_value, progress / 100f)
        );
    }

    private void updateFloatingWindowPreview() {
        int scaleProgress = settingsFloatingWindowScaleSeekBar == null
                ? Math.round(prefsStore.getRouteFloatingWindowScale() * 100f)
                : settingsFloatingWindowScaleSeekBar.getProgress();
        int buttonSizeProgress = settingsFloatingWindowButtonSizeSeekBar == null
                ? Math.round(prefsStore.getRouteFloatingWindowButtonSizeDp())
                : settingsFloatingWindowButtonSizeSeekBar.getProgress();
        int clamped = Math.max(35, Math.min(90, scaleProgress));
        int buttonSize = Math.max(32, Math.min(72, buttonSizeProgress));
        if (settingsFloatingWindowScaleView != null) {
            settingsFloatingWindowScaleView.setText(getString(R.string.route_floating_window_scale_format, clamped));
        }
        if (settingsFloatingWindowButtonSizeView != null) {
            settingsFloatingWindowButtonSizeView.setText(getString(R.string.route_floating_window_button_size_format, buttonSize));
        }
        if (settingsFloatingWindowPreview != null) {
            ViewGroup.LayoutParams params = settingsFloatingWindowPreview.getLayoutParams();
            if (params != null) {
                params.width = Math.round(dp(clamped * 2.1f));
                params.height = Math.round(dp(clamped * 1.45f));
                settingsFloatingWindowPreview.setLayoutParams(params);
            }
            TextView pausePreview = settingsFloatingWindowPreview.findViewById(R.id.tv_dialog_floating_preview_pause);
            TextView resumePreview = settingsFloatingWindowPreview.findViewById(R.id.tv_dialog_floating_preview_resume);
            updatePreviewButtonSize(pausePreview, buttonSize);
            updatePreviewButtonSize(resumePreview, buttonSize);
        }
    }

    private void updatePreviewButtonSize(@Nullable TextView button, int buttonSizeDp) {
        if (button == null) {
            return;
        }
        ViewGroup.LayoutParams params = button.getLayoutParams();
        if (params != null) {
            params.width = Math.round(dp(buttonSizeDp));
            params.height = Math.round(dp(Math.max(24, Math.round(buttonSizeDp * 0.56f))));
            button.setLayoutParams(params);
        }
    }

    private void setupSimulationSettingsNavigator(@NonNull View dialogView) {
        ScrollView scrollView = dialogView.findViewById(R.id.scroll_dialog_settings);
        EditText searchInput = dialogView.findViewById(R.id.et_dialog_settings_search);
        LinearLayout letterRail = dialogView.findViewById(R.id.layout_dialog_settings_letter_rail);
        if (scrollView == null || searchInput == null || letterRail == null) {
            return;
        }

        List<SettingsSection> sections = new ArrayList<>();
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_link),
                getString(R.string.route_settings_letter_link),
                "联动 比例 link ratio"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_steps),
                getString(R.string.route_settings_letter_steps),
                "步数 步频 米数 steps"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_loop),
                getString(R.string.route_settings_letter_loop),
                "循环 次数 loop"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_nmea),
                getString(R.string.route_settings_letter_nmea),
                "NMEA GPS 卫星 信号 精度 更新 interval"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_dynamic),
                getString(R.string.route_settings_letter_dynamic),
                "强度 浮动 dynamic intensity"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_path),
                getString(R.string.route_settings_letter_path),
                "路径 自然 path"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_altitude),
                getString(R.string.route_settings_letter_altitude),
                "altitude height"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_mystery),
                getString(R.string.route_settings_letter_mystery),
                "神秘功能 彩蛋 打卡点 自动切线 步道乐跑 mystery"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_floating),
                getString(R.string.route_settings_letter_floating),
                "悬浮窗 floating overlay"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_ringtone),
                getString(R.string.route_settings_letter_ringtone),
                "铃声 提醒 ringtone"
        ));
        sections.add(new SettingsSection(
                dialogView.findViewById(R.id.section_settings_share),
                getString(R.string.route_settings_letter_share),
                "共享 上传 下载 share"
        ));

        letterRail.removeAllViews();
        for (SettingsSection section : sections) {
            if (section.view == null) {
                continue;
            }
            TextView letterView = new TextView(this);
            letterView.setText(section.letter);
            letterView.setTextColor(Color.parseColor("#54657E"));
            letterView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            letterView.setGravity(Gravity.CENTER);
            letterView.setPadding(0, Math.round(dp(4f)), 0, Math.round(dp(4f)));
            letterView.setOnClickListener(v -> scrollView.post(() -> scrollView.smoothScrollTo(0, section.view.getTop())));
            letterRail.addView(letterView, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
        }

        searchInput.addTextChangedListener(new SimpleTextWatcher() {
            @Override
            public void afterTextChanged(Editable editable) {
                String query = editable == null ? "" : editable.toString().trim().toLowerCase(Locale.getDefault());
                View firstMatch = null;
                for (SettingsSection section : sections) {
                    if (section.view == null) {
                        continue;
                    }
                    boolean matched = TextUtils.isEmpty(query)
                            || section.keywords.toLowerCase(Locale.getDefault()).contains(query)
                            || section.letter.toLowerCase(Locale.getDefault()).contains(query);
                    section.view.setVisibility(matched ? View.VISIBLE : View.GONE);
                    if (matched && firstMatch == null) {
                        firstMatch = section.view;
                    }
                }
                if (firstMatch != null) {
                    View target = firstMatch;
                    scrollView.post(() -> scrollView.smoothScrollTo(0, target.getTop()));
                } else {
                    scrollView.post(() -> scrollView.smoothScrollTo(0, 0));
                }
            }
        });
    }

    private void updatePickerLetterRail(
            @Nullable LinearLayout letterRail,
            @Nullable ListView listView,
            @NonNull List<? extends PickerIndexable> items
    ) {
        if (letterRail == null || listView == null) {
            return;
        }
        letterRail.removeAllViews();
        String lastLetter = null;
        for (PickerIndexable item : items) {
            if (item == null) {
                continue;
            }
            String letter = resolvePickerLetter(item.getSortKey());
            if (TextUtils.equals(lastLetter, letter)) {
                continue;
            }
            lastLetter = letter;
            TextView letterView = new TextView(this);
            letterView.setText(letter);
            letterView.setTextColor(Color.parseColor("#54657E"));
            letterView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            letterView.setGravity(Gravity.CENTER);
            letterView.setPadding(0, Math.round(dp(4f)), 0, Math.round(dp(4f)));
            letterView.setOnClickListener(v -> {
                int targetIndex = findFirstIndexForLetter(items, letter);
                if (targetIndex >= 0) {
                    listView.setSelection(targetIndex);
                }
            });
            letterRail.addView(letterView, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
        }
    }

    private int findFirstIndexForLetter(@NonNull List<? extends PickerIndexable> items, @NonNull String targetLetter) {
        for (int index = 0; index < items.size(); index++) {
            PickerIndexable item = items.get(index);
            if (item != null && TextUtils.equals(resolvePickerLetter(item.getSortKey()), targetLetter)) {
                return index;
            }
        }
        return -1;
    }

    @NonNull
    private String resolvePickerLetter(@Nullable String sortKey) {
        if (TextUtils.isEmpty(sortKey)) {
            return "#";
        }
        char firstChar = Character.toUpperCase(sortKey.charAt(0));
        return firstChar >= 'A' && firstChar <= 'Z' ? String.valueOf(firstChar) : "#";
    }

    private void updateSettingsContentState(@Nullable View content, boolean enabled) {
        if (content == null) {
            return;
        }
        content.setAlpha(enabled ? 1.0f : 0.45f);
        setViewEnabledRecursively(content, enabled);
    }

    private void setViewEnabledRecursively(@Nullable View view, boolean enabled) {
        if (view == null) {
            return;
        }
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                setViewEnabledRecursively(group.getChildAt(index), enabled);
            }
        }
    }

    private void showReminderTonePickerDialog(SimulationDraft draft) {
        draft.setScanning(true);
        draft.setScanProgress(0f);
        ioExecutor.execute(() -> {
            List<RingtoneOption> options = loadRingtoneOptions(draft);
            runOnUiThread(() -> {
                draft.setScanning(false);
                if (isFinishing() || isDestroyed()) {
                    stopReminderFeedback();
                    return;
                }
                showRingtoneOptionsDialog(options, draft);
            });
        });
    }

    private List<RingtoneOption> loadRingtoneOptions(SimulationDraft draft) {
        List<RingtoneOption> options = new ArrayList<>();
        options.add(new RingtoneOption(getString(R.string.route_link_ringtone_default),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)));
        RingtoneManager manager = new RingtoneManager(this);
        manager.setType(RingtoneManager.TYPE_RINGTONE);
        android.database.Cursor cursor = manager.getCursor();
        int total = cursor == null ? 0 : cursor.getCount();
        int processed = 0;
        try {
            while (cursor != null && cursor.moveToNext()) {
                Uri uri = manager.getRingtoneUri(cursor.getPosition());
                if (uri != null) {
                    Ringtone tone = manager.getRingtone(cursor.getPosition());
                    options.add(new RingtoneOption(tone == null ? uri.toString() : tone.getTitle(this), uri));
                }
                processed++;
                float progress = total == 0 ? 1f : processed / (float) total;
                runOnUiThread(() -> draft.setScanProgress(progress));
            }
        } finally {
            if (cursor != null) cursor.close();
        }
        return options;
    }

    private void showRingtoneOptionsDialog(List<RingtoneOption> options, SimulationDraft draft) {
        List<String> labels = new ArrayList<>();
        for (RingtoneOption option : options) labels.add(option.title);
        RouteDialogs.pickWithPreview(this, R.string.route_link_ringtone_title, labels,
                index -> previewReminderTone(options.get(index).uri), index -> {
                    RingtoneOption option = options.get(index);
                    draft.setToneUri(option.uri);
                    draft.setToneTitle(option.title);
                    stopReminderFeedback();
                }, this::stopReminderFeedback);
    }

    private void previewReminderTone(@Nullable Uri uri) {
        stopReminderFeedback();
        if (uri == null) {
            return;
        }
        try {
            activeReminderRingtone = RingtoneManager.getRingtone(this, uri);
            if (activeReminderRingtone != null) {
                activeReminderRingtone.play();
            }
        } catch (Exception exception) {
            GoUtils.DisplayToast(this, getString(R.string.route_link_ringtone_permission_failed));
        }
    }

    private void showPendingCompletionNoticeIfPossible() {
        if (!completionNoticePending) {
            return;
        }
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (!getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            return;
        }
        completionNoticePending = false;
        showCompletionOverlay();
        startCompletionReminder();
    }

    private void showCompletionOverlay() {
        if (panelState != null) {
            panelState.setCompletionVisible(true);
        }
    }

    private void hideCompletionOverlay() {
        if (panelState != null) {
            panelState.setCompletionVisible(false);
        }
    }

    private void acknowledgeCompletionNotice() {
        prefsStore.setRouteCompletionPending(false);
        completionNoticePending = false;
        stopReminderFeedback();
        hideCompletionOverlay();
    }

    private void ensureFloatingWindowPermissionIfNeeded() {
        if (!prefsStore.isRouteFloatingWindowEnabled()) {
            return;
        }
        if (Settings.canDrawOverlays(getApplicationContext())) {
            return;
        }
        GoUtils.showEnableFloatWindowDialog(this);
    }

    private void maybeShowFloatingWindow() {
        if (!shouldShowFloatingWindow()) {
            hideFloatingWindow();
            return;
        }
        if (!Settings.canDrawOverlays(getApplicationContext())) {
            return;
        }
        ensureFloatingWindowView();
        refreshFloatingWindowSizeFromPrefs();
        updateFloatingWindowRoute(viewModel.getSelectedRoute().getValue());
        syncFloatingWindowMarker();
        try {
            if (floatingWindowRoot != null && floatingWindowRoot.getParent() == null) {
                floatingWindowManager.addView(floatingWindowRoot, floatingWindowLayoutParams);
                floatingUi.setVisible(true);
                floatingWindowMapView.onResume();
            } else if (floatingWindowRoot != null) {
                floatingWindowManager.updateViewLayout(floatingWindowRoot, floatingWindowLayoutParams);
            }
            floatingWindowVisible = true;
            updateFloatingWindowControlsState();
        } catch (Exception exception) {
            XLog.e("RouteRunActivity: failed to show floating window: " + exception.getMessage());
        }
    }

    private boolean shouldShowFloatingWindow() {
        return prefsStore.isRouteFloatingWindowEnabled()
                && !isFinishing()
                && !isDestroyed()
                && (Boolean.TRUE.equals(viewModel.isRunning().getValue()) || viewModel.hasActiveSimulation() || realRunLinkRunning);
    }

    private void hideFloatingWindow() {
        if (floatingWindowRoot == null || floatingWindowManager == null || floatingWindowRoot.getParent() == null) {
            floatingWindowVisible = false;
            return;
        }
        try {
            if (floatingWindowMapView != null) {
                floatingWindowMapView.onPause();
            }
            floatingUi.setVisible(false);
            floatingWindowManager.removeViewImmediate(floatingWindowRoot);
        } catch (Exception ignored) {
        }
        floatingWindowVisible = false;
    }

    private void removeFloatingWindow() {
        hideFloatingWindow();
        if (floatingWindowMapView != null) {
            floatingWindowMapView.onDestroy();
        }
        floatingWindowRoot = null;
        floatingWindowBaiduMap = null;
        floatingWindowMapView = null;
        if (floatingUi != null) floatingUi.destroy();
        floatingUi = null;
        floatingWindowMarker = null;
        floatingWindowLayoutParams = null;
    }

    private void ensureFloatingWindowView() {
        if (floatingUi != null) return;
        floatingWindowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        MapView mapView = new MapView(this);
        mapView.showZoomControls(false);
        mapView.showScaleControl(false);
        BaiduMap overlayMap = mapView.getMap();
        overlayMap.setMapType(BaiduMap.MAP_TYPE_NORMAL);
        overlayMap.setMyLocationEnabled(false);
        overlayMap.getUiSettings().setAllGesturesEnabled(false);
        overlayMap.setOnMapClickListener(new BaiduMap.OnMapClickListener() {
            @Override
            public void onMapClick(LatLng latLng) {
                bringRouteRunToFront();
            }

            @Override
            public void onMapPoiClick(com.baidu.mapapi.map.MapPoi mapPoi) {
                bringRouteRunToFront();
            }
        });
        overlayMap.setOnMarkerClickListener(marker -> {
            bringRouteRunToFront();
            return true;
        });
        mapView.setOnClickListener(v -> bringRouteRunToFrontForCompletion());
        floatingUi = new FloatingRouteWindow(this, mapView,
                this::handleFloatingWindowDrag, this::handleFloatingWindowResize,
                this::pauseSimulationFromFloatingWindow, this::resumeSimulationFromFloatingWindow);
        floatingWindowLayoutParams = buildFloatingWindowLayoutParams();
        floatingWindowRoot = floatingUi.getRoot();
        floatingWindowMapView = mapView;
        floatingWindowBaiduMap = overlayMap;
        updateFloatingWindowControlsState();
    }

    private void updateFloatingWindowControlsState() {
        if (floatingUi == null) return;
        floatingUi.setRunning(Boolean.TRUE.equals(viewModel.isRunning().getValue()));
        floatingUi.setResumable(viewModel.hasResumableSimulationForSelectedRoute());
    }

    private WindowManager.LayoutParams buildFloatingWindowLayoutParams() {
        float scale = prefsStore.getRouteFloatingWindowScale();
        int width = Math.round(getResources().getDisplayMetrics().widthPixels * scale);
        int height = Math.max(Math.round(width * 0.72f), Math.round(dp(180f)));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        params.format = PixelFormat.RGBA_8888;
        params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        params.gravity = Gravity.START | Gravity.TOP;
        params.width = width;
        params.height = height;
        params.x = Math.max(0, getResources().getDisplayMetrics().widthPixels - width - Math.round(dp(12f)));
        params.y = Math.round(dp(112f));
        return params;
    }

    private void refreshFloatingWindowSizeFromPrefs() {
        if (floatingWindowLayoutParams == null) {
            return;
        }
        floatingUi.setButtonSize(Math.round(prefsStore.getRouteFloatingWindowButtonSizeDp()));
        updateFloatingWindowLayoutForScale(prefsStore.getRouteFloatingWindowScale(), false);
    }

    private void updateFloatingWindowLayoutForScale(float scale, boolean updateWindow) {
        if (floatingWindowLayoutParams == null) {
            return;
        }
        float clampedScale = Math.max(0.35f, Math.min(0.90f, scale));
        int displayWidth = getResources().getDisplayMetrics().widthPixels;
        int width = Math.round(displayWidth * clampedScale);
        int height = Math.max(Math.round(width * 0.72f), Math.round(dp(180f)));
        floatingWindowLayoutParams.width = width;
        floatingWindowLayoutParams.height = height;
        floatingWindowLayoutParams.x = Math.max(0, Math.min(floatingWindowLayoutParams.x, displayWidth - width));
        if (updateWindow && floatingWindowRoot != null && floatingWindowRoot.getParent() != null && floatingWindowManager != null) {
            try {
                floatingWindowManager.updateViewLayout(floatingWindowRoot, floatingWindowLayoutParams);
            } catch (Exception exception) {
                XLog.e("RouteRunActivity: failed to resize floating window: " + exception.getMessage());
            }
        }
    }

    private void updateFloatingWindowRoute(@Nullable RouteDefinition routeDefinition) {
        if (floatingUi != null) {
            floatingUi.setTitle(routeTitleForFloatingWindow(routeDefinition));
        }
        if (floatingWindowBaiduMap == null) {
            return;
        }
        floatingWindowBaiduMap.clear();
        floatingWindowMarker = null;
        if (routeDefinition == null || routeDefinition.getPoints().isEmpty()) {
            return;
        }
        List<LatLng> latLngs = new ArrayList<>();
        for (RoutePoint routePoint : routeDefinition.getPoints()) {
            latLngs.add(new LatLng(routePoint.getBdLatitude(), routePoint.getBdLongitude()));
        }
        if (latLngs.size() > 1) {
            floatingWindowBaiduMap.addOverlay(new PolylineOptions()
                    .width(8)
                    .color(0xAA1565C0)
                    .points(latLngs));
        }
        floatingWindowBaiduMap.setMapStatus(MapStatusUpdateFactory.newMapStatus(
                new MapStatus.Builder()
                        .target(latLngs.get(0))
                        .zoom(18f)
                        .build()
        ));
        syncFloatingWindowMarker();
    }

    private void syncFloatingWindowMarker() {
        if (floatingWindowBaiduMap == null || !floatingWindowHasPoint) {
            return;
        }
        LatLng latLng = new LatLng(floatingWindowBdLatitude, floatingWindowBdLongitude);
        if (floatingWindowMarker == null) {
            floatingWindowMarker = (Marker) floatingWindowBaiduMap.addOverlay(new MarkerOptions()
                    .position(latLng)
                    .icon(getSimulationProgressDescriptor()));
        } else {
            floatingWindowMarker.setPosition(latLng);
        }
        floatingWindowBaiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLng(latLng));
    }

    private String routeTitleForFloatingWindow(@Nullable RouteDefinition routeDefinition) {
        if (routeDefinition == null || TextUtils.isEmpty(routeDefinition.getName())) {
            return getString(R.string.route_floating_window_title);
        }
        return getString(R.string.route_floating_window_title) + " · " + routeDefinition.getName();
    }

    private void updateFloatingWindowPosition(double longitude, double latitude) {
        double[] bdCoordinates = MapUtils.wgs2bd09(longitude, latitude);
        floatingWindowBdLongitude = bdCoordinates[0];
        floatingWindowBdLatitude = bdCoordinates[1];
        floatingWindowHasPoint = true;
        syncFloatingWindowMarker();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private boolean handleFloatingWindowDrag(View view, MotionEvent event) {
        if (event == null || floatingWindowRoot == null || floatingWindowLayoutParams == null || floatingWindowManager == null) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                floatingWindowDragStartRawX = event.getRawX();
                floatingWindowDragStartRawY = event.getRawY();
                floatingWindowDragStartX = floatingWindowLayoutParams.x;
                floatingWindowDragStartY = floatingWindowLayoutParams.y;
                return true;
            case MotionEvent.ACTION_MOVE:
                int deltaX = Math.round(event.getRawX() - floatingWindowDragStartRawX);
                int deltaY = Math.round(event.getRawY() - floatingWindowDragStartRawY);
                floatingWindowLayoutParams.x = Math.max(0, floatingWindowDragStartX + deltaX);
                floatingWindowLayoutParams.y = Math.max(0, floatingWindowDragStartY + deltaY);
                try {
                    floatingWindowManager.updateViewLayout(floatingWindowRoot, floatingWindowLayoutParams);
                } catch (Exception ignored) {
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                return true;
            default:
                return false;
        }
    }

    private boolean handleFloatingWindowResize(View view, MotionEvent event) {
        if (event == null || floatingWindowRoot == null || floatingWindowLayoutParams == null || floatingWindowManager == null) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                floatingWindowResizeStartRawX = event.getRawX();
                floatingWindowResizeStartRawY = event.getRawY();
                floatingWindowResizeStartScale = floatingWindowLayoutParams.width
                        / (float) Math.max(1, getResources().getDisplayMetrics().widthPixels);
                return true;
            case MotionEvent.ACTION_MOVE:
                float deltaX = event.getRawX() - floatingWindowResizeStartRawX;
                float deltaY = event.getRawY() - floatingWindowResizeStartRawY;
                float scaleDelta = ((-deltaX) + deltaY) / Math.max(1f, getResources().getDisplayMetrics().widthPixels);
                updateFloatingWindowLayoutForScale(floatingWindowResizeStartScale + scaleDelta, true);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float currentScale = floatingWindowLayoutParams.width
                        / (float) Math.max(1, getResources().getDisplayMetrics().widthPixels);
                prefsStore.saveRouteFloatingWindowSettings(
                        prefsStore.isRouteFloatingWindowEnabled(),
                        currentScale,
                        prefsStore.getRouteFloatingWindowButtonSizeDp()
                );
                return true;
            default:
                return false;
        }
    }

    private void bringRouteRunToFrontForCompletion() {
        bringRouteRunToFront();
    }

    private void bringRouteRunToFront() {
        Intent intent = new Intent(this, RouteRunActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
    }

    private void startCompletionReminder() {
        Uri ringtoneUri = TextUtils.isEmpty(prefsStore.getRouteReminderToneUri())
                ? RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                : Uri.parse(prefsStore.getRouteReminderToneUri());
        previewReminderTone(ringtoneUri);
        mainHandler.postDelayed(reminderReplayRunnable, REMINDER_REPLAY_INTERVAL_MILLIS);
        startCompletionVibration();
    }

    private void replayCompletionReminder() {
        if (panelState == null || !panelState.getCompletionVisible()) {
            return;
        }
        Uri ringtoneUri = TextUtils.isEmpty(prefsStore.getRouteReminderToneUri())
                ? RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                : Uri.parse(prefsStore.getRouteReminderToneUri());
        previewReminderTone(ringtoneUri);
        mainHandler.postDelayed(reminderReplayRunnable, REMINDER_REPLAY_INTERVAL_MILLIS);
    }

    private void startCompletionVibration() {
        if (vibrator == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(COMPLETION_VIBRATION_PATTERN, 1));
        } else {
            vibrator.vibrate(COMPLETION_VIBRATION_PATTERN, 1);
        }
    }

    private void stopReminderFeedback() {
        mainHandler.removeCallbacks(reminderReplayRunnable);
        if (activeReminderRingtone != null && activeReminderRingtone.isPlaying()) {
            activeReminderRingtone.stop();
        }
        activeReminderRingtone = null;
        if (vibrator != null) {
            vibrator.cancel();
        }
    }

    private void togglePanelCollapsed() {
        panelCollapsed = !panelCollapsed;
        updatePanelCollapsedState();
    }

    private void updatePanelCollapsedState() {
        panelState.setCollapsed(panelCollapsed);
    }

    @Nullable
    private <T extends View> T findFirstViewOfType(ViewGroup parent, Class<T> type) {
        for (int index = 0; index < parent.getChildCount(); index++) {
            View child = parent.getChildAt(index);
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof ViewGroup) {
                T nested = findFirstViewOfType((ViewGroup) child, type);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    private void restoreLastRouteSelection() {
        String routeId = prefsStore.getLastRouteId();
        if (TextUtils.isEmpty(routeId)) {
            return;
        }
        try {
            viewModel.selectRouteById(routeId);
        } catch (Exception ignored) {
            // Ignore when the previous route no longer exists.
        }
    }

    private final class ServiceGateway implements LocationSimulationGateway {
        @Override
        public void pushLocation(double longitude, double latitude, double altitude, float speed, float bearing) {
            updateFloatingWindowPosition(longitude, latitude);
            if (serviceBinder != null) {
                serviceBinder.setMotion(longitude, latitude, altitude, speed, bearing);
                XLog.d("RouteRunActivity: pushed motion directly to ServiceGo");
            } else {
                pendingMotion = new PendingMotion(longitude, latitude, altitude, speed, bearing);
                XLog.d("RouteRunActivity: cached pending motion, ServiceGo binder not ready");
            }
        }
    }

    private void flushPendingMotion() {
        if (serviceBinder == null || pendingMotion == null) {
            return;
        }
        PendingMotion motion = pendingMotion;
        pendingMotion = null;
        serviceBinder.setMotion(
                motion.longitude,
                motion.latitude,
                motion.altitude,
                motion.speed,
                motion.bearing
        );
        XLog.d("RouteRunActivity: flushed pending motion to ServiceGo");
    }

    private static final class PendingMotion {
        private final double longitude;
        private final double latitude;
        private final double altitude;
        private final float speed;
        private final float bearing;

        private PendingMotion(double longitude, double latitude, double altitude, float speed, float bearing) {
            this.longitude = longitude;
            this.latitude = latitude;
            this.altitude = altitude;
            this.speed = speed;
            this.bearing = bearing;
        }
    }

    private static final class ScreenRouteProjection {
        private final int segmentStartIndex;
        private final RoutePoint projectedPoint;
        private final double distanceToRoutePixels;

        private ScreenRouteProjection(
                int segmentStartIndex,
                @NonNull RoutePoint projectedPoint,
                double distanceToRoutePixels
        ) {
            this.segmentStartIndex = segmentStartIndex;
            this.projectedPoint = projectedPoint;
            this.distanceToRoutePixels = distanceToRoutePixels;
        }
    }

    private static final class SegmentProjection {
        private final double segmentRatio;
        private final double distancePixels;

        private SegmentProjection(double segmentRatio, double distancePixels) {
            this.segmentRatio = segmentRatio;
            this.distancePixels = distancePixels;
        }
    }

    @NonNull
    private BitmapDescriptor getSimulationProgressDescriptor() {
        if (simulationProgressDescriptor == null) {
            simulationProgressDescriptor = createCircleMarkerDescriptor(18, "#D32F2F");
        }
        return simulationProgressDescriptor;
    }

    @NonNull
    private BitmapDescriptor getRouteEditVertexDescriptor() {
        if (routeEditVertexDescriptor == null) {
            routeEditVertexDescriptor = createCircleMarkerDescriptor(14, "#2E7D32");
        }
        return routeEditVertexDescriptor;
    }

    @NonNull
    private BitmapDescriptor getRouteEditVertexSelectedDescriptor() {
        if (routeEditVertexSelectedDescriptor == null) {
            routeEditVertexSelectedDescriptor = createCircleMarkerDescriptor(18, "#F57C00");
        }
        return routeEditVertexSelectedDescriptor;
    }

    @NonNull
    private BitmapDescriptor createCircleMarkerDescriptor(int sizeDp, @NonNull String fillColor) {
        int sizePx = Math.max(1, Math.round(getResources().getDisplayMetrics().density * sizeDp));
        Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float center = sizePx / 2f;
        float outerRadius = center;
        float innerRadius = Math.max(1f, outerRadius - (getResources().getDisplayMetrics().density * 3f));

        Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        strokePaint.setColor(Color.WHITE);
        strokePaint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(center, center, outerRadius, strokePaint);

        Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        fillPaint.setColor(Color.parseColor(fillColor));
        fillPaint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(center, center, innerRadius, fillPaint);
        return BitmapDescriptorFactory.fromBitmap(bitmap);
    }

    private void recycleMapDescriptors() {
        if (simulationProgressDescriptor != null) {
            simulationProgressDescriptor.recycle();
            simulationProgressDescriptor = null;
        }
        if (routeEditVertexDescriptor != null) {
            routeEditVertexDescriptor.recycle();
            routeEditVertexDescriptor = null;
        }
        if (routeEditVertexSelectedDescriptor != null) {
            routeEditVertexSelectedDescriptor.recycle();
            routeEditVertexSelectedDescriptor = null;
        }
    }

    private static final class SearchableRouteItem implements PickerIndexable {
        private final SharedRouteSummary summary;
        private final String displayText;
        private final String sortKey;

        private SearchableRouteItem(SharedRouteSummary summary, String displayText, String sortKey) {
            this.summary = summary;
            this.displayText = displayText;
            this.sortKey = sortKey;
        }

        @NonNull
        @Override
        public String getSortKey() {
            return sortKey;
        }
    }

    private static final class SearchableNfcItem implements PickerIndexable {
        private final SharedNfcEntry entry;
        private final String displayText;
        private final String sortKey;

        private SearchableNfcItem(SharedNfcEntry entry, String displayText, String sortKey) {
            this.entry = entry;
            this.displayText = displayText;
            this.sortKey = sortKey;
        }

        @NonNull
        @Override
        public String getSortKey() {
            return sortKey;
        }
    }

    private static final class SearchableSimulationConfigItem implements PickerIndexable {
        private final SharedSimulationConfigEntry entry;
        private final String displayText;
        private final String sortKey;

        private SearchableSimulationConfigItem(SharedSimulationConfigEntry entry, String displayText, String sortKey) {
            this.entry = entry;
            this.displayText = displayText;
            this.sortKey = sortKey;
        }

        @NonNull
        @Override
        public String getSortKey() {
            return sortKey;
        }
    }

    private static final class RingtoneOption {
        private final String title;
        private final Uri uri;

        private RingtoneOption(String title, Uri uri) {
            this.title = title;
            this.uri = uri;
        }
    }

    private static final class SettingsSection {
        private final View view;
        private final String letter;
        private final String keywords;

        private SettingsSection(@Nullable View view, @NonNull String letter, @NonNull String keywords) {
            this.view = view;
            this.letter = letter;
            this.keywords = keywords;
        }
    }

    private interface PickerIndexable {
        @NonNull String getSortKey();
    }

    private abstract static class SimpleTextWatcher implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            // No-op.
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            // No-op.
        }
    }

    private List<SearchableRouteItem> buildRouteItems(List<SharedRouteSummary> routes) {
        List<SearchableRouteItem> items = new ArrayList<>();
        for (SharedRouteSummary route : routes) {
            String privacyTag = route.isPrivacyMode() ? getString(R.string.route_shared_privacy_tag) + " " : "";
            String displayText = String.format(
                    Locale.getDefault(),
                    "%s%s · %d %s",
                    privacyTag,
                    route.getName(),
                    route.getPointCount(),
                    getString(R.string.route_points_unit)
            );
            items.add(new SearchableRouteItem(route, displayText, SearchSortUtils.buildSortKey(route.getName())));
        }
        items.sort(Comparator.comparing(item -> item.sortKey));
        return items;
    }

    private void fillRouteAdapter(ArrayAdapter<String> adapter, List<SearchableRouteItem> items) {
        adapter.clear();
        if (items.isEmpty()) {
            adapter.add(getString(R.string.searchable_picker_empty));
        } else {
            for (SearchableRouteItem item : items) {
                adapter.add(item.displayText);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void filterRouteItems(
            String query,
            List<SearchableRouteItem> sourceItems,
            List<SearchableRouteItem> filteredItems,
            ArrayAdapter<String> adapter
    ) {
        filteredItems.clear();
        for (SearchableRouteItem item : sourceItems) {
            if (SearchSortUtils.matches(query, item.summary.getName())) {
                filteredItems.add(item);
            }
        }
        fillRouteAdapter(adapter, filteredItems);
    }

    private List<SearchableSimulationConfigItem> buildSimulationConfigItems(List<SharedSimulationConfigEntry> entries) {
        List<SearchableSimulationConfigItem> items = new ArrayList<>();
        for (SharedSimulationConfigEntry entry : entries) {
            String displayText = String.format(
                    Locale.getDefault(),
                    "%s [%s] 循环 %d",
                    entry.getName(),
                    TextUtils.isEmpty(entry.getAuthorName()) ? "匿名" : entry.getAuthorName(),
                    entry.getLoopCount()
            );
            items.add(new SearchableSimulationConfigItem(
                    entry,
                    displayText,
                    SearchSortUtils.buildSortKey(entry.getName())
            ));
        }
        items.sort(Comparator.comparing(item -> item.sortKey));
        return items;
    }

    private void fillSimulationConfigAdapter(ArrayAdapter<String> adapter, List<SearchableSimulationConfigItem> items) {
        adapter.clear();
        if (items.isEmpty()) {
            adapter.add(getString(R.string.searchable_picker_empty));
        } else {
            for (SearchableSimulationConfigItem item : items) {
                adapter.add(item.displayText);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void filterSimulationConfigItems(
            String query,
            List<SearchableSimulationConfigItem> sourceItems,
            List<SearchableSimulationConfigItem> filteredItems,
            ArrayAdapter<String> adapter
    ) {
        filteredItems.clear();
        for (SearchableSimulationConfigItem item : sourceItems) {
            if (SearchSortUtils.matches(query, item.entry.getName())
                    || SearchSortUtils.matches(query, item.entry.getAuthorName())) {
                filteredItems.add(item);
            }
        }
        fillSimulationConfigAdapter(adapter, filteredItems);
    }

    private List<SearchableNfcItem> buildNfcItems(List<SharedNfcEntry> entries) {
        List<SearchableNfcItem> items = new ArrayList<>();
        for (SharedNfcEntry entry : entries) {
            String displayText = entry.getName() + " · " + entry.getPackageName();
            items.add(new SearchableNfcItem(entry, displayText, SearchSortUtils.buildSortKey(entry.getName())));
        }
        items.sort(Comparator.comparing(item -> item.sortKey));
        return items;
    }

    private void fillNfcAdapter(ArrayAdapter<String> adapter, List<SearchableNfcItem> items) {
        adapter.clear();
        if (items.isEmpty()) {
            adapter.add(getString(R.string.searchable_picker_empty));
        } else {
            for (SearchableNfcItem item : items) {
                adapter.add(item.displayText);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void filterNfcItems(
            String query,
            List<SearchableNfcItem> sourceItems,
            List<SearchableNfcItem> filteredItems,
            ArrayAdapter<String> adapter
    ) {
        filteredItems.clear();
        for (SearchableNfcItem item : sourceItems) {
            if (SearchSortUtils.matches(query, item.entry.getName())
                    || SearchSortUtils.matches(query, item.entry.getPackageName())) {
                filteredItems.add(item);
            }
        }
        fillNfcAdapter(adapter, filteredItems);
    }
}
