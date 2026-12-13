package com.acooldog.toolbox.mystery.ui;

import android.content.Context;
import android.graphics.Color;
import android.text.InputType;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.acooldog.toolbox.R;
import com.acooldog.toolbox.mystery.domain.CheckpointCardSnapshot;
import com.acooldog.toolbox.mystery.domain.CheckpointRouteMapping;
import com.acooldog.toolbox.mystery.domain.MysteryEntryPolicy;
import com.acooldog.toolbox.mystery.domain.MysteryFeatureConfig;
import com.acooldog.toolbox.mystery.service.MysteryMonitorBridge;
import com.acooldog.toolbox.mystery.service.MysteryMonitorBridge.DiagnosticStatus;
import com.acooldog.toolbox.route.domain.model.RouteDefinition;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;

/** 参数弹窗内的临时编辑状态只在确认保存时导出。 */
public final class MysterySettingsSectionController {
    private final Context context;
    private final Supplier<List<RouteDefinition>> routesProvider;
    private final Switch enabledSwitch;
    private final RadioGroup entryPolicyGroup;
    private final LinearLayout mappingsList;
    private final TextView diagnosticText;
    private final List<CheckpointRouteMapping> mappings;
    private AlertDialog mappingDialog;

    public MysterySettingsSectionController(View dialogView, MysteryFeatureConfig config,
            Supplier<List<RouteDefinition>> routesProvider) {
        context = dialogView.getContext();
        this.routesProvider = routesProvider;
        mappings = new ArrayList<>(config.getMappings());
        enabledSwitch = dialogView.findViewById(R.id.switch_dialog_mystery_enabled);
        entryPolicyGroup = dialogView.findViewById(R.id.rg_dialog_mystery_entry_policy);
        mappingsList = dialogView.findViewById(R.id.layout_dialog_mystery_mappings_list);
        diagnosticText = dialogView.findViewById(R.id.tv_dialog_mystery_diagnostic);
        View content = dialogView.findViewById(R.id.layout_dialog_mystery_content);
        enabledSwitch.setChecked(config.isEnabled());
        content.setVisibility(config.isEnabled() ? View.VISIBLE : View.GONE);
        enabledSwitch.setOnCheckedChangeListener((button, checked) -> {
            content.setVisibility(checked ? View.VISIBLE : View.GONE);
            if (checked) {
                refreshDiagnostics();
            }
        });
        entryPolicyGroup.check(config.getEntryPolicy() == MysteryEntryPolicy.ROUTE_START
                ? R.id.rb_dialog_mystery_start : R.id.rb_dialog_mystery_nearest);
        dialogView.findViewById(R.id.btn_dialog_mystery_add_mapping)
                .setOnClickListener(view -> showMappingDialog(null));
        dialogView.findViewById(R.id.btn_dialog_mystery_refresh_diagnostic)
                .setOnClickListener(view -> refreshDiagnostics());
        renderMappings();
        refreshDiagnostics();
    }

    private void refreshDiagnostics() {
        DiagnosticStatus status = MysteryMonitorBridge.getInstance().getDiagnosticStatus();
        CheckpointCardSnapshot checkpoints = status.checkpoints;
        Date updatedAt = new Date(status.updatedAtMillis);
        diagnosticText.setText(context.getString(R.string.route_mystery_diagnostic_summary,
                status.running ? "运行中" : "未运行", status.sessionMessage,
                status.width > 0 ? status.width + "×" + status.height : "尚无画面", status.frameState.label,
                status.ocrPreview.isEmpty() ? "—" : status.ocrPreview,
                checkpoints == null ? "—" : checkpoints.getActiveCheckpoints().toString(),
                checkpoints == null ? "—" : checkpoints.getCompletedCheckpoints().toString(),
                status.decision.isEmpty() ? "—" : status.decision,
                status.lastAction.isEmpty() ? "—" : status.lastAction,
                status.updatedAtMillis == 0 ? "—" : DateFormat.getDateFormat(context).format(updatedAt)
                        + " " + DateFormat.getTimeFormat(context).format(updatedAt)));
    }

    public MysteryFeatureConfig collectConfig() {
        MysteryEntryPolicy policy = entryPolicyGroup.getCheckedRadioButtonId() == R.id.rb_dialog_mystery_start
                ? MysteryEntryPolicy.ROUTE_START : MysteryEntryPolicy.NEAREST_POINT;
        return new MysteryFeatureConfig(enabledSwitch.isChecked(), policy, mappings);
    }

    public void onDismiss() {
        if (mappingDialog != null) {
            mappingDialog.dismiss();
            mappingDialog = null;
        }
    }

    private List<RouteDefinition> getRoutes() {
        List<RouteDefinition> routes = routesProvider.get();
        return routes == null ? Collections.emptyList() : routes;
    }

    private void renderMappings() {
        mappingsList.removeAllViews();
        if (mappings.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setText(R.string.route_mystery_mappings_empty);
            mappingsList.addView(empty);
            return;
        }
        List<RouteDefinition> routes = getRoutes();
        for (CheckpointRouteMapping mapping : mappings) {
            View row = LayoutInflater.from(context).inflate(R.layout.item_mystery_mapping_row, mappingsList, false);
            TextView checkpoint = row.findViewById(R.id.tv_mystery_checkpoint);
            TextView routeName = row.findViewById(R.id.tv_mystery_route);
            checkpoint.setText(mapping.getCheckpointName());
            RouteDefinition route = null;
            for (RouteDefinition candidate : routes) {
                if (candidate.getId().equals(mapping.getRouteId())) {
                    route = candidate;
                    break;
                }
            }
            if (route == null) {
                routeName.setText(R.string.route_mystery_route_missing);
                routeName.setTextColor(Color.rgb(183, 28, 28));
            } else {
                routeName.setText(route.getName());
            }
            row.findViewById(R.id.btn_mystery_edit).setOnClickListener(view -> showMappingDialog(mapping));
            row.findViewById(R.id.btn_mystery_delete).setOnClickListener(view -> {
                mappings.remove(mapping);
                renderMappings();
            });
            mappingsList.addView(row);
        }
    }

    private void showMappingDialog(CheckpointRouteMapping editing) {
        List<RouteDefinition> routes = new ArrayList<>(getRoutes());
        if (routes.isEmpty()) {
            Toast.makeText(context, R.string.route_mystery_no_routes_available, Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(20 * context.getResources().getDisplayMetrics().density);
        form.setPadding(padding, padding, padding, 0);
        EditText nameInput = new EditText(context);
        nameInput.setInputType(InputType.TYPE_CLASS_TEXT);
        nameInput.setHint(R.string.route_mystery_checkpoint_hint);
        if (editing != null) {
            nameInput.setText(editing.getCheckpointName());
        }
        form.addView(nameInput);
        TextView routeLabel = new TextView(context);
        routeLabel.setText(R.string.route_mystery_select_route_label);
        form.addView(routeLabel);
        Spinner routePicker = new Spinner(context);
        List<String> names = new ArrayList<>();
        int selectedIndex = 0;
        for (int index = 0; index < routes.size(); index++) {
            RouteDefinition route = routes.get(index);
            names.add(route.getName());
            if (editing != null && route.getId().equals(editing.getRouteId())) {
                selectedIndex = index;
            }
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        routePicker.setAdapter(adapter);
        routePicker.setSelection(selectedIndex);
        form.addView(routePicker);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(editing == null ? R.string.route_mystery_add_mapping_title
                        : R.string.route_mystery_edit_mapping_title)
                .setView(form)
                .setPositiveButton(R.string.route_link_settings_confirm, null)
                .setNegativeButton(R.string.route_link_settings_cancel, null)
                .create();
        mappingDialog = dialog;
        dialog.setOnDismissListener(ignored -> mappingDialog = null);
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String name = nameInput.getText().toString().trim();
            if (name.isEmpty()) {
                nameInput.setError(context.getString(R.string.route_mystery_checkpoint_empty));
                return;
            }
            String routeId = routes.get(routePicker.getSelectedItemPosition()).getId();
            boolean duplicate = false;
            for (CheckpointRouteMapping mapping : mappings) {
                if (mapping != editing && mapping.getCheckpointName().equals(name)) {
                    duplicate = true;
                    break;
                }
            }
            mappings.remove(editing);
            mappings.removeIf(mapping -> mapping.getCheckpointName().equals(name));
            mappings.add(new CheckpointRouteMapping(name, routeId));
            if (duplicate) {
                Toast.makeText(context, R.string.route_mystery_checkpoint_duplicate, Toast.LENGTH_SHORT).show();
            }
            renderMappings();
            dialog.dismiss();
        }));
        dialog.show();
    }
}
