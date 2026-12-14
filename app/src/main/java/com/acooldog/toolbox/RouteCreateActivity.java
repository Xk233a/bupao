package com.acooldog.toolbox;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioGroup;
import android.widget.SearchView;
import android.widget.SimpleAdapter;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import com.acooldog.toolbox.ui.RouteDialogs;
import androidx.compose.ui.platform.ComposeView;
import androidx.lifecycle.ViewModelProvider;

import com.acooldog.toolbox.route.domain.model.RouteDefinition;
import com.acooldog.toolbox.route.domain.model.RoutePoint;
import com.acooldog.toolbox.route.domain.model.RouteShareInfo;
import com.acooldog.toolbox.route.domain.service.RouteEditUtils;
import com.acooldog.toolbox.route.presentation.RouteCreateViewModel;
import com.acooldog.toolbox.route.presentation.RouteModule;
import com.acooldog.toolbox.share.domain.model.SharedRoutePayload;
import com.acooldog.toolbox.share.presentation.ShareModule;
import com.acooldog.toolbox.ui.CreatePanelBinding;
import com.acooldog.toolbox.ui.CreatePanelState;
import com.acooldog.toolbox.utils.GoUtils;
import com.acooldog.toolbox.utils.MapUtils;
import com.baidu.location.BDAbstractLocationListener;
import com.baidu.location.BDLocation;
import com.baidu.location.LocationClient;
import com.baidu.location.LocationClientOption;
import com.baidu.mapapi.map.BaiduMap;
import com.baidu.mapapi.map.BitmapDescriptor;
import com.baidu.mapapi.map.BitmapDescriptorFactory;
import com.baidu.mapapi.map.MapStatusUpdateFactory;
import com.baidu.mapapi.map.MapView;
import com.baidu.mapapi.map.Marker;
import com.baidu.mapapi.map.MarkerOptions;
import com.baidu.mapapi.map.OverlayOptions;
import com.baidu.mapapi.map.PolylineOptions;
import com.baidu.mapapi.model.LatLng;
import com.baidu.mapapi.search.core.PoiInfo;
import com.baidu.mapapi.search.core.SearchResult;
import com.baidu.mapapi.search.poi.OnGetPoiSearchResultListener;
import com.baidu.mapapi.search.poi.PoiCitySearchOption;
import com.baidu.mapapi.search.poi.PoiDetailResult;
import com.baidu.mapapi.search.poi.PoiDetailSearchResult;
import com.baidu.mapapi.search.poi.PoiIndoorResult;
import com.baidu.mapapi.search.poi.PoiResult;
import com.baidu.mapapi.search.poi.PoiSearch;
import com.baidu.mapapi.search.route.BikingRouteResult;
import com.baidu.mapapi.search.route.DrivingRouteResult;
import com.baidu.mapapi.search.route.IndoorRouteResult;
import com.baidu.mapapi.search.route.IntegralRouteResult;
import com.baidu.mapapi.search.route.MassTransitRouteResult;
import com.baidu.mapapi.search.route.OnGetRoutePlanResultListener;
import com.baidu.mapapi.search.route.PlanNode;
import com.baidu.mapapi.search.route.RoutePlanSearch;
import com.baidu.mapapi.search.route.TransitRouteResult;
import com.baidu.mapapi.search.route.WalkingRouteLine;
import com.baidu.mapapi.search.route.WalkingRoutePlanOption;
import com.baidu.mapapi.search.route.WalkingRouteResult;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class RouteCreateActivity extends BaseActivity {
    public static final String EXTRA_EDIT_ROUTE_ID = "edit_route_id";

    private static final String PREF_ROUTE_RECORD_INTERVAL_SECONDS = "pref_route_record_interval_seconds";
    private static final String PREF_ROUTE_CREATE = "route_create_prefs";
    private static final String MARKER_INDEX_KEY = "marker_index";
    private static final String MARKER_TYPE_KEY = "marker_type";
    private static final String MARKER_TYPE_START = "start";
    private static final String MARKER_TYPE_VERTEX = "vertex";
    private static final double DEFAULT_ALTITUDE = 55d;
    private static final float DEFAULT_ZOOM_LEVEL = 18f;
    private static final double ROUTE_CLOSED_TOLERANCE = 0.0000001d;
    private static final int DEFAULT_RECORD_INTERVAL_SECONDS = 3;
    private static final int MIN_RECORD_INTERVAL_SECONDS = 1;
    private static final int LOCATION_REFRESH_INTERVAL_MS = 1000;
    private static final int TOOL_MODE_DRAW = 0;
    private static final int TOOL_MODE_EDIT = 1;
    private static final double ROUTE_INSERT_MAX_DISTANCE_METERS = 20d;

    private MapView mapView;
    private BaiduMap baiduMap;
    private RouteCreateViewModel viewModel;
    private LocationClient locationClient;
    private LatLng currentLocation;
    private BDLocation lastLocationFix;
    private ExecutorService ioExecutor;
    private PoiSearch poiSearch;
    private RoutePlanSearch routePlanSearch;
    private boolean snapPending;
    private LatLng pendingSnapTarget;
    private String currentCity = "";
    private CreatePanelState createState;
    private boolean isRecording;
    private boolean hasCenteredOnLocation;
    private int recordIntervalSeconds;
    private int toolMode = TOOL_MODE_DRAW;
    private int selectedPointIndex = -1;
    private boolean toolboxCollapsed;
    private boolean closeRoutePromptVisible;
    private String editingRouteId;
    private String editingRouteName;
    private RouteShareInfo editingShareInfo = RouteShareInfo.NONE;
    private BitmapDescriptor routeVertexDescriptor;
    private BitmapDescriptor routeVertexSelectedDescriptor;
    private final Handler recordHandler = new Handler(Looper.getMainLooper());
    private final Runnable recordRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isRecording) {
                return;
            }
            appendRecordedLocation(lastLocationFix);
            recordHandler.postDelayed(this, recordIntervalSeconds * 1000L);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_route_create);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
        }

        viewModel = new ViewModelProvider(this).get(RouteCreateViewModel.class);
        mapView = findViewById(R.id.map_create);
        baiduMap = mapView.getMap();
        ioExecutor = Executors.newSingleThreadExecutor();
        recordIntervalSeconds = getSharedPreferences(PREF_ROUTE_CREATE, MODE_PRIVATE)
                .getInt(PREF_ROUTE_RECORD_INTERVAL_SECONDS, DEFAULT_RECORD_INTERVAL_SECONDS);

        initMap();
        initButtons();
        initSearch();
        initRoutePlanSearch();
        initLocationClient();
        observeRoutePoints();
        loadEditingRouteIfNeeded();
        updateCreateModeUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapView.onResume();
    }

    @Override
    protected void onPause() {
        mapView.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopRecordScheduler();
        if (locationClient != null) {
            locationClient.stop();
        }
        if (poiSearch != null) {
            poiSearch.destroy();
        }
        if (routePlanSearch != null) {
            routePlanSearch.destroy();
        }
        if (ioExecutor != null) {
            ioExecutor.shutdownNow();
        }
        recycleMarkerDescriptors();
        mapView.onDestroy();
        super.onDestroy();
    }

    @Override
    public boolean onSupportNavigateUp() {
        if (isRecording) {
            GoUtils.DisplayToast(this, getString(R.string.route_record_exit_while_recording));
            return true;
        }
        finish();
        return true;
    }

    @Override
    public void onBackPressed() {
        if (isRecording) {
            GoUtils.DisplayToast(this, getString(R.string.route_record_exit_while_recording));
            return;
        }
        super.onBackPressed();
    }

    private void initMap() {
        mapView.showZoomControls(false);
        baiduMap.setMapType(BaiduMap.MAP_TYPE_NORMAL);
        baiduMap.setOnMapClickListener(new BaiduMap.OnMapClickListener() {
            @Override
            public void onMapClick(LatLng latLng) {
                if (createState != null) {
                    createState.setSearchResults(java.util.Collections.emptyList());
                }
                if (isRecordModeEnabled()) {
                    return;
                }
                if (toolMode == TOOL_MODE_EDIT) {
                    if (selectedPointIndex >= 0) {
                        viewModel.replacePointAt(selectedPointIndex, buildMovedRoutePoint(
                                viewModel.getCurrentPoints().get(selectedPointIndex),
                                latLng
                        ));
                        return;
                    }
                    if (insertRoutePointNearClick(latLng)) {
                        return;
                    }
                    selectedPointIndex = -1;
                    closeRoutePromptVisible = false;
                    updateCreateModeUi();
                    drawRoute(viewModel.getCurrentPoints());
                    return;
                }
                closeRoutePromptVisible = false;
                if (createState.getSnapActive() && !snapPending) {
                    List<RoutePoint> currentPoints = viewModel.getCurrentPoints();
                    if (!currentPoints.isEmpty()) {
                        requestSnappedPoint(currentPoints.get(currentPoints.size() - 1), latLng);
                        return;
                    }
                }
                viewModel.addPoint(buildRoutePoint(latLng, DEFAULT_ALTITUDE));
            }

            @Override
            public void onMapPoiClick(com.baidu.mapapi.map.MapPoi mapPoi) {
                // No-op.
            }
        });
        baiduMap.setOnMarkerClickListener(this::handleMarkerClick);
    }

    private boolean handleMarkerClick(Marker marker) {
        if (isRecordModeEnabled()) {
            return false;
        }
        if (marker == null || marker.getExtraInfo() == null) {
            return false;
        }
        String markerType = marker.getExtraInfo().getString(MARKER_TYPE_KEY, MARKER_TYPE_VERTEX);
        if (toolMode == TOOL_MODE_EDIT) {
            int tappedIndex = marker.getExtraInfo().getInt(MARKER_INDEX_KEY, -1);
            selectedPointIndex = tappedIndex == selectedPointIndex ? -1 : tappedIndex;
            closeRoutePromptVisible = false;
            updateCreateModeUi();
            drawRoute(viewModel.getCurrentPoints());
            return true;
        }
        if (MARKER_TYPE_START.equals(markerType) && canCloseCurrentRoute()) {
            closeRoutePromptVisible = true;
            selectedPointIndex = -1;
            updateCreateModeUi();
            return true;
        }
        closeRoutePromptVisible = false;
        updateCreateModeUi();
        return false;
    }

    private void initButtons() {
        createState = new CreatePanelState();
        createState.setRecordLabelRes(R.string.route_record_start_button);
        createState.setOnClear(() -> {
            if (isRecording) {
                return;
            }
            selectedPointIndex = -1;
            closeRoutePromptVisible = false;
            viewModel.clear();
            updateCreateModeUi();
        });
        createState.setOnSave(this::showSaveDialog);
        createState.setOnRecord(this::toggleRecording);
        createState.setOnRecordSettings(this::showRecordSettingsDialog);
        createState.setOnRecordModeChange(isChecked -> {
            if (isRecording && !isChecked) {
                createState.setRecordMode(true);
                GoUtils.DisplayToast(this, getString(R.string.route_record_exit_while_recording));
                return;
            }
            if (isChecked) {
                switchToolMode(TOOL_MODE_DRAW);
            }
            updateCreateModeUi();
        });
        createState.setOnDraw(() -> switchToolMode(TOOL_MODE_DRAW));
        createState.setOnEdit(() -> switchToolMode(TOOL_MODE_EDIT));
        createState.setOnAutoAdd(this::showAutoAddPointsDialog);
        createState.setOnAutoReduce(this::showAutoReducePointsDialog);
        createState.setOnSmooth(this::showSmoothCornersDialog);
        createState.setOnSnapToggle(() -> createState.setSnapActive(!createState.getSnapActive()));
        createState.setOnUndo(() -> {
            selectedPointIndex = -1;
            closeRoutePromptVisible = false;
            viewModel.undo();
        });
        createState.setOnRedo(() -> {
            selectedPointIndex = -1;
            closeRoutePromptVisible = false;
            viewModel.redo();
        });
        createState.setOnKeep(this::clearSelectedPoint);
        createState.setOnDelete(this::deleteSelectedPoint);
        createState.setOnToggleToolbox(() -> {
            toolboxCollapsed = !toolboxCollapsed;
            updateCreateModeUi();
        });
        createState.setOnClose(this::closeCurrentRoute);
        createState.setOnLocate(this::moveToCurrentLocation);
        createState.setOnMapTypeChange(type ->
                baiduMap.setMapType(type == 0 ? BaiduMap.MAP_TYPE_NORMAL : BaiduMap.MAP_TYPE_SATELLITE));
        createState.setOnSearchQueryChange(query -> {
            if (TextUtils.isEmpty(query)) {
                createState.setSearchResults(java.util.Collections.emptyList());
            } else {
                requestPoiSearch(query);
            }
        });
        createState.setOnSearchPick(index -> {
            List<CreatePanelState.PoiItem> results = createState.getSearchResults();
            if (index < 0 || index >= results.size()) {
                return;
            }
            CreatePanelState.PoiItem item = results.get(index);
            baiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLngZoom(
                    new LatLng(item.latitude, item.longitude), DEFAULT_ZOOM_LEVEL));
            createState.setSearchResults(java.util.Collections.emptyList());
        });
        CreatePanelBinding.bindTop(findViewById(R.id.route_create_top_container), createState);
        CreatePanelBinding.bindBottom(findViewById(R.id.layout_bottom_control), createState);
        CreatePanelBinding.bindToolbox(findViewById(R.id.route_create_toolbox_container), createState);
    }

    private void initSearch() {
        poiSearch = PoiSearch.newInstance();
        poiSearch.setOnGetPoiSearchResultListener(new OnGetPoiSearchResultListener() {
            @Override
            public void onGetPoiResult(PoiResult poiResult) {
                if (poiResult == null || poiResult.getAllPoi() == null) {
                    createState.setSearchResults(java.util.Collections.emptyList());
                    return;
                }
                createState.setSearchResults(buildPoiItems(poiResult.getAllPoi()));
            }

            @Override
            public void onGetPoiDetailResult(PoiDetailResult poiDetailResult) {
                // No-op.
            }

            @Override
            public void onGetPoiDetailResult(PoiDetailSearchResult poiDetailSearchResult) {
                // No-op.
            }

            @Override
            public void onGetPoiIndoorResult(PoiIndoorResult poiIndoorResult) {
                // No-op.
            }
        });
    }

    private void initRoutePlanSearch() {
        routePlanSearch = RoutePlanSearch.newInstance();
        routePlanSearch.setOnGetRoutePlanResultListener(new OnGetRoutePlanResultListener() {
            @Override
            public void onGetWalkingRouteResult(WalkingRouteResult result) {
                applySnappedWalkingResult(result);
            }

            @Override
            public void onGetTransitRouteResult(TransitRouteResult result) {
            }

            @Override
            public void onGetMassTransitRouteResult(MassTransitRouteResult result) {
            }

            @Override
            public void onGetDrivingRouteResult(DrivingRouteResult result) {
            }

            @Override
            public void onGetIndoorRouteResult(IndoorRouteResult result) {
            }

            @Override
            public void onGetBikingRouteResult(BikingRouteResult result) {
            }

            @Override
            public void onGetIntegralRouteResult(IntegralRouteResult result) {
            }
        });
    }

    private void requestSnappedPoint(@NonNull RoutePoint from, @NonNull LatLng target) {
        pendingSnapTarget = target;
        snapPending = true;
        WalkingRoutePlanOption option = new WalkingRoutePlanOption()
                .from(PlanNode.withLocation(new LatLng(from.getBdLatitude(), from.getBdLongitude())))
                .to(PlanNode.withLocation(target));
        if (!routePlanSearch.walkingSearch(option)) {
            snapPending = false;
            pendingSnapTarget = null;
            viewModel.addPoint(buildRoutePoint(target, DEFAULT_ALTITUDE));
        }
    }

    private void applySnappedWalkingResult(@Nullable WalkingRouteResult result) {
        snapPending = false;
        LatLng target = pendingSnapTarget;
        pendingSnapTarget = null;
        if (target == null) {
            return;
        }
        List<LatLng> wayPoints = null;
        if (result != null && result.error == SearchResult.ERRORNO.NO_ERROR
                && result.getRouteLines() != null && !result.getRouteLines().isEmpty()) {
            wayPoints = new ArrayList<>();
            for (WalkingRouteLine.WalkingStep step : result.getRouteLines().get(0).getAllStep()) {
                if (step.getWayPoints() != null) {
                    wayPoints.addAll(step.getWayPoints());
                }
            }
        }
        if (wayPoints == null || wayPoints.size() < 2) {
            viewModel.addPoint(buildRoutePoint(target, DEFAULT_ALTITUDE));
            GoUtils.DisplayToast(this, getString(R.string.route_snap_fallback));
            return;
        }
        List<RoutePoint> snappedPoints = new ArrayList<>(wayPoints.size() - 1);
        for (int index = 1; index < wayPoints.size(); index++) {
            snappedPoints.add(buildRoutePoint(wayPoints.get(index), DEFAULT_ALTITUDE));
        }
        viewModel.addPoints(snappedPoints);
    }

    private void requestPoiSearch(String keyword) {
        if (TextUtils.isEmpty(keyword)) {
            return;
        }
        try {
            String city = TextUtils.isEmpty(currentCity) ? "北京" : currentCity;
            poiSearch.searchInCity(
                    new PoiCitySearchOption()
                            .city(city)
                            .keyword(keyword)
                            .pageCapacity(20)
                            .pageNum(0)
                            .cityLimit(false)
                            .isReturnAddr(true)
            );
        } catch (Exception ignored) {
            createState.setSearchResults(java.util.Collections.emptyList());
        }
    }

    @NonNull
    private List<CreatePanelState.PoiItem> buildPoiItems(List<PoiInfo> poiInfos) {
        List<CreatePanelState.PoiItem> data = new ArrayList<>();
        for (PoiInfo info : poiInfos) {
            if (info == null || info.location == null) {
                continue;
            }
            String city = info.city == null ? "" : info.city;
            String area = info.area == null ? "" : info.area;
            String address = info.address == null ? "" : info.address;
            data.add(new CreatePanelState.PoiItem(
                    info.name == null ? "" : info.name,
                    (city + " " + area + " " + address).trim(),
                    info.location.latitude,
                    info.location.longitude
            ));
        }
        return data;
    }

    private void initLocationClient() {
        try {
            locationClient = new LocationClient(getApplicationContext());
        } catch (Exception exception) {
            GoUtils.DisplayToast(this, "定位组件初始化失败");
            return;
        }
        locationClient.registerLocationListener(new BDAbstractLocationListener() {
            @Override
            public void onReceiveLocation(BDLocation bdLocation) {
                if (bdLocation == null || bdLocation.getLatitude() == 0 || bdLocation.getLongitude() == 0) {
                    return;
                }
                lastLocationFix = bdLocation;
                currentLocation = new LatLng(bdLocation.getLatitude(), bdLocation.getLongitude());
                if (!TextUtils.isEmpty(bdLocation.getCity())) {
                    currentCity = bdLocation.getCity();
                }
                if (!hasCenteredOnLocation) {
                    hasCenteredOnLocation = true;
                    baiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLngZoom(currentLocation, DEFAULT_ZOOM_LEVEL));
                } else if (isRecording) {
                    baiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLng(currentLocation));
                }
            }
        });
        LocationClientOption option = new LocationClientOption();
        option.setLocationMode(LocationClientOption.LocationMode.Hight_Accuracy);
        option.setOpenGnss(true);
        option.setCoorType("bd09ll");
        option.setScanSpan(LOCATION_REFRESH_INTERVAL_MS);
        option.setIsNeedAddress(true);
        option.setLocationNotify(true);
        option.setIgnoreKillProcess(true);
        option.SetIgnoreCacheException(true);
        option.setIsNeedAltitude(true);
        locationClient.setLocOption(option);
        locationClient.start();
    }

    private void observeRoutePoints() {
        viewModel.getRoutePoints().observe(this, routePoints -> {
            if (selectedPointIndex >= routePoints.size()) {
                selectedPointIndex = -1;
            }
            if (!canCloseCurrentRoute()) {
                closeRoutePromptVisible = false;
            }
            drawRoute(routePoints);
            updateCreateModeUi();
        });
    }

    private void loadEditingRouteIfNeeded() {
        String routeId = getIntent().getStringExtra(EXTRA_EDIT_ROUTE_ID);
        if (TextUtils.isEmpty(routeId)) {
            return;
        }
        RouteDefinition routeDefinition = findLocalRoute(routeId);
        if (routeDefinition == null) {
            GoUtils.DisplayToast(this, getString(R.string.route_edit_missing));
            finish();
            return;
        }
        editingRouteId = routeDefinition.getId();
        editingRouteName = routeDefinition.getName();
        editingShareInfo = routeDefinition.getShareInfo();
        viewModel.loadPoints(routeDefinition.getPoints());
        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setTitle(R.string.route_edit_title);
        }
        createState.setHintText(getString(R.string.route_edit_loaded));
    }

    @Nullable
    private RouteDefinition findLocalRoute(@NonNull String routeId) {
        for (RouteDefinition routeDefinition : getLocalRoutes()) {
            if (routeId.equals(routeDefinition.getId())) {
                return routeDefinition;
            }
        }
        return null;
    }

    private void drawRoute(@Nullable List<RoutePoint> routePoints) {
        baiduMap.clear();
        if (routePoints == null || routePoints.isEmpty()) {
            return;
        }

        List<LatLng> latLngs = new ArrayList<>(routePoints.size());
        for (RoutePoint routePoint : routePoints) {
            latLngs.add(new LatLng(routePoint.getBdLatitude(), routePoint.getBdLongitude()));
        }

        if (latLngs.size() > 1) {
            OverlayOptions polyline = new PolylineOptions()
                    .width(8)
                    .color(0xAA2E7D32)
                    .points(latLngs);
            baiduMap.addOverlay(polyline);
        }

        if (toolMode == TOOL_MODE_EDIT && !isRecordModeEnabled()) {
            for (int index = 0; index < latLngs.size(); index++) {
                MarkerOptions markerOptions = new MarkerOptions()
                        .position(latLngs.get(index))
                        .icon(index == selectedPointIndex
                                ? getSelectedRouteVertexDescriptor()
                                : getRouteVertexDescriptor());
                android.os.Bundle bundle = new android.os.Bundle();
                bundle.putInt(MARKER_INDEX_KEY, index);
                bundle.putString(MARKER_TYPE_KEY, MARKER_TYPE_VERTEX);
                markerOptions.extraInfo(bundle);
                baiduMap.addOverlay(markerOptions);
            }
        } else {
            LatLng firstPoint = latLngs.get(0);
            LatLng lastPoint = latLngs.get(latLngs.size() - 1);
            MarkerOptions startMarker = new MarkerOptions()
                    .position(firstPoint)
                    .icon(getRouteVertexDescriptor());
            android.os.Bundle startBundle = new android.os.Bundle();
            startBundle.putInt(MARKER_INDEX_KEY, 0);
            startBundle.putString(MARKER_TYPE_KEY, MARKER_TYPE_START);
            startMarker.extraInfo(startBundle);
            baiduMap.addOverlay(startMarker);
            if (latLngs.size() > 1) {
                MarkerOptions endMarker = new MarkerOptions()
                        .position(lastPoint)
                        .icon(getSelectedRouteVertexDescriptor());
                android.os.Bundle endBundle = new android.os.Bundle();
                endBundle.putInt(MARKER_INDEX_KEY, latLngs.size() - 1);
                endBundle.putString(MARKER_TYPE_KEY, MARKER_TYPE_VERTEX);
                endMarker.extraInfo(endBundle);
                baiduMap.addOverlay(endMarker);
            }
        }

        LatLng target = selectedPointIndex >= 0 && selectedPointIndex < latLngs.size()
                ? latLngs.get(selectedPointIndex)
                : latLngs.get(latLngs.size() - 1);
        baiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLng(target));
    }

    private void moveToCurrentLocation() {
        if (currentLocation == null) {
            GoUtils.DisplayToast(this, "正在定位，请稍后重试");
            return;
        }
        baiduMap.animateMapStatus(MapStatusUpdateFactory.newLatLngZoom(currentLocation, DEFAULT_ZOOM_LEVEL));
    }

    private void toggleRecording() {
        if (isRecording) {
            stopRecording();
            return;
        }
        if (!createState.getRecordMode()) {
            return;
        }

        isRecording = true;
        appendRecordedLocation(lastLocationFix);
        startRecordScheduler();
        updateCreateModeUi();
        GoUtils.DisplayToast(
                this,
                getString(lastLocationFix == null ? R.string.route_record_waiting_location : R.string.route_record_started)
        );
    }

    private void stopRecording() {
        isRecording = false;
        stopRecordScheduler();
        updateCreateModeUi();
        if (!viewModel.canSave()) {
            GoUtils.DisplayToast(this, getString(R.string.route_record_need_points));
            return;
        }
        showRecordingStopDialog();
    }

    private void showRecordingStopDialog() {
        RouteDialogs.decision(this, R.string.route_record_stop_dialog_title, R.string.route_record_stop_dialog_message,
                R.string.route_record_stop_save_option, this::showSaveDialog, R.string.route_record_stop_share_option,
                () -> showShareDetailDialog(getCurrentRouteName(), new ArrayList<>(viewModel.getCurrentPoints())));
    }

    private boolean appendRecordedLocation(@Nullable BDLocation bdLocation) {
        if (bdLocation == null || bdLocation.getLatitude() == 0 || bdLocation.getLongitude() == 0) {
            return false;
        }
        LatLng latLng = new LatLng(bdLocation.getLatitude(), bdLocation.getLongitude());
        viewModel.addPoint(buildRoutePoint(latLng, sanitizeAltitude(bdLocation)), false);
        return true;
    }

    private void startRecordScheduler() {
        stopRecordScheduler();
        recordHandler.postDelayed(recordRunnable, recordIntervalSeconds * 1000L);
    }

    private void stopRecordScheduler() {
        recordHandler.removeCallbacks(recordRunnable);
    }

    private void showRecordSettingsDialog() {
        if (isRecording) {
            GoUtils.DisplayToast(this, getString(R.string.route_record_setting_stop_first));
            return;
        }
        RouteDialogs.input(this, R.string.route_record_setting_title, getString(R.string.route_record_setting_message),
                R.string.route_record_setting_confirm, RouteDialogs.Field.NUMBER,
                String.valueOf(recordIntervalSeconds), null, 0, (rawValue, extra, checked) -> {
                    try {
                        int value = Integer.parseInt(rawValue);
                        if (value < MIN_RECORD_INTERVAL_SECONDS) {
                            throw new IllegalArgumentException("interval too small");
                        }
                        recordIntervalSeconds = value;
                        getSharedPreferences(PREF_ROUTE_CREATE, MODE_PRIVATE)
                                .edit()
                                .putInt(PREF_ROUTE_RECORD_INTERVAL_SECONDS, recordIntervalSeconds)
                                .apply();
                        updateCreateModeUi();
                        GoUtils.DisplayToast(this, getString(R.string.route_record_setting_saved, recordIntervalSeconds));
                        return true;
                    } catch (Exception exception) {
                        GoUtils.DisplayToast(this, getString(R.string.route_record_setting_invalid));
                        return false;
                    }
                });
    }

    private void switchToolMode(int newMode) {
        if (isRecordModeEnabled()) {
            return;
        }
        toolMode = newMode;
        closeRoutePromptVisible = false;
        if (toolMode != TOOL_MODE_EDIT) {
            selectedPointIndex = -1;
        }
        drawRoute(viewModel.getCurrentPoints());
        updateCreateModeUi();
    }

    private void showAutoAddPointsDialog() {
        if (isRecording) {
            return;
        }
        if (viewModel.getCurrentPoints().size() < 2) {
            GoUtils.DisplayToast(this, getString(R.string.route_auto_add_need_points));
            return;
        }
        RouteDialogs.input(this, R.string.route_auto_add_title, getString(R.string.route_auto_add_message),
                R.string.route_auto_add_confirm, RouteDialogs.Field.NUMBER,
                "10", null, R.string.route_auto_add_hint, (rawValue, extra, checked) -> {
                    try {
                        int count = Integer.parseInt(rawValue);
                        if (count <= 0) {
                            throw new IllegalArgumentException("count must be positive");
                        }
                        selectedPointIndex = -1;
                        closeRoutePromptVisible = false;
                        viewModel.setPoints(RouteEditUtils.insertEvenlySpacedPoints(viewModel.getCurrentPoints(), count));
                        GoUtils.DisplayToast(this, getString(R.string.route_auto_add_success, count));
                        return true;
                    } catch (Exception exception) {
                        GoUtils.DisplayToast(this, getString(R.string.route_auto_add_invalid));
                        return false;
                    }
                });
    }

    private void showAutoReducePointsDialog() {
        if (isRecording) {
            return;
        }
        List<RoutePoint> currentPoints = viewModel.getCurrentPoints();
        if (currentPoints.size() < 3) {
            GoUtils.DisplayToast(this, getString(R.string.route_auto_reduce_need_points));
            return;
        }
        int keyPointCount = RouteEditUtils.countKeyRoutePoints(currentPoints);
        int maxRemoveCount = RouteEditUtils.countRemovableRoutePoints(currentPoints);
        if (maxRemoveCount <= 0) {
            GoUtils.DisplayToast(this, getString(R.string.route_auto_reduce_nothing));
            return;
        }
        RouteDialogs.input(this, R.string.route_auto_reduce_title, getString(
                        R.string.route_auto_reduce_message,
                        currentPoints.size(),
                        keyPointCount,
                        maxRemoveCount
                ),
                R.string.route_auto_reduce_confirm, RouteDialogs.Field.NUMBER,
                String.valueOf(Math.min(10, maxRemoveCount)), null, R.string.route_auto_reduce_hint, (rawValue, extra, checked) -> {
                    try {
                        int count = Integer.parseInt(rawValue);
                        if (count <= 0 || count > maxRemoveCount) {
                            throw new IllegalArgumentException("count out of range");
                        }
                        selectedPointIndex = -1;
                        closeRoutePromptVisible = false;
                        viewModel.setPoints(RouteEditUtils.removeEvenlySpacedNonKeyPoints(currentPoints, count));
                        GoUtils.DisplayToast(this, getString(R.string.route_auto_reduce_success, count));
                        return true;
                    } catch (Exception exception) {
                        GoUtils.DisplayToast(this, getString(R.string.route_auto_reduce_invalid, maxRemoveCount));
                        return false;
                    }
                });
    }

    private void showSmoothCornersDialog() {
        if (isRecording) {
            return;
        }
        if (viewModel.getCurrentPoints().size() < 3) {
            GoUtils.DisplayToast(this, getString(R.string.route_smooth_corner_need_points));
            return;
        }
        RouteDialogs.input(this, R.string.route_smooth_corner_title, getString(R.string.route_smooth_corner_message),
                R.string.route_smooth_corner_confirm, RouteDialogs.Field.DECIMAL,
                "3.0", null, R.string.route_smooth_corner_hint, (rawValue, extra, checked) -> {
                    try {
                        double radiusMeters = Double.parseDouble(rawValue);
                        if (radiusMeters <= 0d) {
                            throw new IllegalArgumentException("radius must be positive");
                        }
                        List<RoutePoint> smoothedPoints = RouteEditUtils.smoothRightAngles(
                                viewModel.getCurrentPoints(),
                                radiusMeters,
                                85d,
                                95d
                        );
                        if (smoothedPoints.size() == viewModel.getCurrentPoints().size()) {
                            GoUtils.DisplayToast(this, getString(R.string.route_smooth_corner_no_match));
                            return false;
                        }
                        selectedPointIndex = -1;
                        closeRoutePromptVisible = false;
                        viewModel.setPoints(smoothedPoints);
                        GoUtils.DisplayToast(this, getString(R.string.route_smooth_corner_success));
                        return true;
                    } catch (Exception exception) {
                        GoUtils.DisplayToast(this, getString(R.string.route_smooth_corner_invalid));
                        return false;
                    }
                });
    }

    private void clearSelectedPoint() {
        selectedPointIndex = -1;
        closeRoutePromptVisible = false;
        updateCreateModeUi();
        drawRoute(viewModel.getCurrentPoints());
    }

    private void deleteSelectedPoint() {
        if (selectedPointIndex < 0) {
            return;
        }
        viewModel.removePointAt(selectedPointIndex);
        selectedPointIndex = -1;
        closeRoutePromptVisible = false;
        GoUtils.DisplayToast(this, getString(R.string.route_selected_point_deleted));
    }

    private void closeCurrentRoute() {
        if (!canCloseCurrentRoute()) {
            closeRoutePromptVisible = false;
            updateCreateModeUi();
            return;
        }
        List<RoutePoint> points = viewModel.getCurrentPoints();
        RoutePoint startPoint = points.get(0);
        viewModel.addPoint(new RoutePoint(
                startPoint.getBdLongitude(),
                startPoint.getBdLatitude(),
                startPoint.getWgsLongitude(),
                startPoint.getWgsLatitude(),
                startPoint.getAltitude()
        ));
        closeRoutePromptVisible = false;
        GoUtils.DisplayToast(this, getString(R.string.route_closed_success));
    }

    private boolean canCloseCurrentRoute() {
        List<RoutePoint> points = viewModel.getCurrentPoints();
        return points.size() >= 3 && !isRouteClosed(points);
    }

    private boolean isRouteClosed(@Nullable List<RoutePoint> points) {
        if (points == null || points.size() < 2) {
            return false;
        }
        RoutePoint firstPoint = points.get(0);
        RoutePoint lastPoint = points.get(points.size() - 1);
        return Math.abs(firstPoint.getBdLongitude() - lastPoint.getBdLongitude()) <= ROUTE_CLOSED_TOLERANCE
                && Math.abs(firstPoint.getBdLatitude() - lastPoint.getBdLatitude()) <= ROUTE_CLOSED_TOLERANCE;
    }

    private double sanitizeAltitude(@NonNull BDLocation bdLocation) {
        double altitude = bdLocation.getAltitude();
        if (Double.isNaN(altitude) || Double.isInfinite(altitude)) {
            return DEFAULT_ALTITUDE;
        }
        return altitude;
    }

    @NonNull
    private RoutePoint buildRoutePoint(@NonNull LatLng latLng, double altitude) {
        double[] wgsCoordinates = MapUtils.bd2wgs(latLng.longitude, latLng.latitude);
        return new RoutePoint(
                latLng.longitude,
                latLng.latitude,
                wgsCoordinates[0],
                wgsCoordinates[1],
                altitude
        );
    }

    @NonNull
    private RoutePoint buildMovedRoutePoint(@NonNull RoutePoint sourcePoint, @NonNull LatLng latLng) {
        return buildRoutePoint(latLng, sourcePoint.getAltitude());
    }

    private boolean insertRoutePointNearClick(@NonNull LatLng latLng) {
        List<RoutePoint> currentPoints = viewModel.getCurrentPoints();
        if (currentPoints.size() < 2) {
            return false;
        }
        RouteEditUtils.ProjectionResult projectionResult = RouteEditUtils.projectPointOntoRoute(
                currentPoints,
                buildRoutePoint(latLng, DEFAULT_ALTITUDE)
        );
        if (!projectionResult.isValid()
                || projectionResult.getDistanceToRouteMeters() > ROUTE_INSERT_MAX_DISTANCE_METERS) {
            return false;
        }
        viewModel.setPoints(RouteEditUtils.insertPointOnRoute(currentPoints, projectionResult));
        selectedPointIndex = projectionResult.getSegmentStartIndex() + 1;
        closeRoutePromptVisible = false;
        return true;
    }

    private void updateCreateModeUi() {
        boolean recordModeEnabled = isRecordModeEnabled();
        createState.setRecordEnabled(recordModeEnabled || isRecording);
        createState.setRecordLabelRes(isRecording ? R.string.route_record_stop_button : R.string.route_record_start_button);
        createState.setClearEnabled(!isRecording);
        createState.setSaveEnabled(!isRecording);
        boolean showCloseRoute = !isRecording
                && !recordModeEnabled
                && toolMode == TOOL_MODE_DRAW
                && closeRoutePromptVisible
                && canCloseCurrentRoute();
        createState.setCloseVisible(showCloseRoute);

        boolean showToolbox = !recordModeEnabled && !isRecording && !toolboxCollapsed;
        createState.setToolboxVisible(showToolbox);
        createState.setToolboxCollapsed(toolboxCollapsed);
        createState.setDrawEnabled(toolMode != TOOL_MODE_DRAW);
        createState.setEditEnabled(toolMode != TOOL_MODE_EDIT && !viewModel.getCurrentPoints().isEmpty());
        createState.setAutoAddEnabled(!isRecording && viewModel.getCurrentPoints().size() >= 2);
        createState.setAutoReduceEnabled(!isRecording
                && viewModel.getCurrentPoints().size() >= 3
                && RouteEditUtils.countRemovableRoutePoints(viewModel.getCurrentPoints()) > 0);
        createState.setSmoothEnabled(!isRecording && viewModel.getCurrentPoints().size() >= 3);
        createState.setSnapEnabled(!isRecording && toolMode == TOOL_MODE_DRAW);
        createState.setUndoEnabled(!isRecording && viewModel.canUndo());
        createState.setRedoEnabled(!isRecording && viewModel.canRedo());
        boolean showSelectedActions = showToolbox && toolMode == TOOL_MODE_EDIT && selectedPointIndex >= 0;
        createState.setKeepVisible(showSelectedActions);
        createState.setDeleteVisible(showSelectedActions);
        createState.setSelectedPointText(showSelectedActions
                ? getString(R.string.route_selected_point_format, selectedPointIndex + 1)
                : "");

        if (isRecording) {
            createState.setHintText(getString(R.string.route_record_hint_active, viewModel.getCurrentPoints().size()));
        } else if (recordModeEnabled) {
            createState.setHintText(getString(R.string.route_record_hint_idle, recordIntervalSeconds));
        } else if (toolMode == TOOL_MODE_EDIT) {
            createState.setHintText(selectedPointIndex >= 0
                    ? getString(R.string.route_edit_selected_click_hint, selectedPointIndex + 1)
                    : getString(R.string.route_edit_mode_click_hint));
        } else if (closeRoutePromptVisible && canCloseCurrentRoute()) {
            createState.setHintText(getString(R.string.route_close_hint));
        } else if (!TextUtils.isEmpty(editingRouteId)) {
            createState.setHintText(getString(R.string.route_draw_mode_hint));
        } else {
            createState.setHintText(getString(R.string.route_draw_hint));
        }
    }

    private boolean isRecordModeEnabled() {
        return createState != null && createState.getRecordMode();
    }

    private void showSaveDialog() {
        if (isRecording) {
            return;
        }
        if (!viewModel.canSave()) {
            GoUtils.DisplayToast(this, "至少绘制两个点后才能保存");
            return;
        }

        RouteDialogs.input(this, TextUtils.isEmpty(editingRouteId) ? R.string.route_save_button : R.string.route_edit_title,
                null, R.string.route_save_button, RouteDialogs.Field.NAME, getCurrentRouteName(), null,
                R.string.route_name_placeholder, (name, extra, checked) -> {
                    List<RoutePoint> points = new ArrayList<>(viewModel.getCurrentPoints());
                    String routeId = editingRouteId;
                    RouteShareInfo info = editingShareInfo;
                    createState.setSaveEnabled(false);
                    ioExecutor.execute(() -> {
                        try {
                            if (TextUtils.isEmpty(routeId)) {
                                viewModel.saveRoute(name, points, RouteShareInfo.NONE);
                            } else {
                                viewModel.updateRoute(routeId, name, points, info);
                            }
                            runOnUiThread(() -> {
                                if (isDestroyed() || isFinishing()) return;
                                GoUtils.DisplayToast(this, getString(R.string.route_saved_notice));
                                finish();
                            });
                        } catch (Exception exception) {
                            runOnUiThread(() -> {
                                if (isDestroyed() || isFinishing()) return;
                                updateCreateModeUi();
                                GoUtils.DisplayToast(this, getString(R.string.route_save_error_notice));
                            });
                        }
                    });
                    return true;
                });
    }

    private void showShareDialog() {
        if (isRecording) {
            return;
        }
        boolean hasCurrentPoints = viewModel.canSave();
        List<RouteDefinition> localRoutes = getLocalRoutes();
        boolean hasLocalRoutes = !localRoutes.isEmpty();
        if (!hasCurrentPoints && !hasLocalRoutes) {
            GoUtils.DisplayToast(this, getString(R.string.route_share_need_points));
            return;
        }

        if (hasCurrentPoints && hasLocalRoutes) {
            RouteDialogs.decision(this, R.string.route_share_dialog_title, 0,
                    R.string.route_share_current_option,
                    () -> showShareDetailDialog(getCurrentRouteName(), new ArrayList<>(viewModel.getCurrentPoints())),
                    R.string.route_share_local_option, () -> showLocalRouteSelector(localRoutes));
            return;
        }

        if (hasCurrentPoints) {
            showShareDetailDialog(getCurrentRouteName(), new ArrayList<>(viewModel.getCurrentPoints()));
            return;
        }

        showLocalRouteSelector(localRoutes);
    }

    private void showLocalRouteSelector(List<RouteDefinition> routes) {
        List<String> labels = new ArrayList<>();
        for (RouteDefinition route : routes) labels.add(route.getName());
        RouteDialogs.pick(this, R.string.route_share_select_local_title, labels, index -> {
            RouteDefinition selected = routes.get(index);
            showShareDetailDialog(selected.getName(), new ArrayList<>(selected.getPoints()));
        });
    }

    private void showShareDetailDialog(String defaultName, List<RoutePoint> points) {
        RouteDialogs.input(this, R.string.route_share_dialog_title, null, R.string.route_share_confirm,
                RouteDialogs.Field.SHARE, defaultName, null, R.string.route_share_name_hint,
                (name, extra, privacy) -> {
                    uploadSharedRoute(name, privacy, points);
                    return true;
                });
    }

    private void uploadSharedRoute(String routeName, boolean privacyMode, List<RoutePoint> points) {
        if (!GoUtils.isNetworkAvailable(this)) {
            GoUtils.DisplayToast(this, getString(R.string.app_error_network));
            return;
        }
        GoUtils.DisplayToast(this, getString(R.string.route_share_uploading));
        ioExecutor.execute(() -> {
            try {
                SharedRoutePayload payload = ShareModule.from(getApplicationContext())
                        .shareApiClient()
                        .uploadRoute(routeName, privacyMode, points);
                String localName = TextUtils.isEmpty(payload.getName()) ? routeName : payload.getName();
                RouteDefinition routeDefinition;
                if (TextUtils.isEmpty(editingRouteId)) {
                    routeDefinition = viewModel.saveRoute(localName, points, payload.toShareInfo(false));
                } else {
                    routeDefinition = viewModel.updateRoute(editingRouteId, localName, points, payload.toShareInfo(false));
                    editingRouteId = routeDefinition.getId();
                }
                editingRouteName = routeDefinition.getName();
                editingShareInfo = routeDefinition.getShareInfo();
                runOnUiThread(() -> {
                    GoUtils.DisplayToast(
                            this,
                            getString(privacyMode ? R.string.route_share_success_private : R.string.route_share_success)
                    );
                    finish();
                });
            } catch (Exception exception) {
                runOnUiThread(() -> GoUtils.DisplayToast(this, buildDetailedToast(R.string.route_share_failed, exception)));
            }
        });
    }

    @NonNull
    private List<RouteDefinition> getLocalRoutes() {
        try {
            return RouteModule.from(getApplicationContext()).getRoutesUseCase().execute();
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    private String getCurrentRouteName() {
        return TextUtils.isEmpty(editingRouteName) ? buildDefaultRouteName() : editingRouteName;
    }

    private String buildDetailedToast(int prefixResId, Exception exception) {
        String detail = exception == null || exception.getMessage() == null ? "" : exception.getMessage().trim();
        if (detail.isEmpty()) {
            return getString(prefixResId);
        }
        return getString(prefixResId) + " " + detail;
    }

    private String buildDefaultRouteName() {
        return "route_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
    }

    @NonNull
    private BitmapDescriptor getRouteVertexDescriptor() {
        if (routeVertexDescriptor == null) {
            routeVertexDescriptor = createCircleMarkerDescriptor(14, "#2E7D32");
        }
        return routeVertexDescriptor;
    }

    @NonNull
    private BitmapDescriptor getSelectedRouteVertexDescriptor() {
        if (routeVertexSelectedDescriptor == null) {
            routeVertexSelectedDescriptor = createCircleMarkerDescriptor(18, "#F57C00");
        }
        return routeVertexSelectedDescriptor;
    }

    @NonNull
    private BitmapDescriptor createCircleMarkerDescriptor(int sizeDp, @NonNull String fillColor) {
        int sizePx = Math.max(1, Math.round(getResources().getDisplayMetrics().density * sizeDp));
        Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float center = sizePx / 2f;
        float outerRadius = center;
        float innerRadius = Math.max(1f, outerRadius - (getResources().getDisplayMetrics().density * 2f));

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

    private void recycleMarkerDescriptors() {
        if (routeVertexDescriptor != null) {
            routeVertexDescriptor.recycle();
            routeVertexDescriptor = null;
        }
        if (routeVertexSelectedDescriptor != null) {
            routeVertexSelectedDescriptor.recycle();
            routeVertexSelectedDescriptor = null;
        }
    }
}
