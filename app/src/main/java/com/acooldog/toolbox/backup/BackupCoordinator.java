package com.acooldog.toolbox.backup;

import android.content.Context;
import android.net.Uri;

import android.os.Handler;
import android.os.Looper;

import com.acooldog.toolbox.backup.data.BackupSettingsStores;
import com.acooldog.toolbox.backup.domain.BackupService;
import com.acooldog.toolbox.backup.domain.RouteTextStore;
import com.acooldog.toolbox.backup.domain.SettingsSnapshotStore;
import com.acooldog.toolbox.config.SimulationPrefsStore;
import com.acooldog.toolbox.route.presentation.RouteModule;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Android glue for export/import: runs all file IO and JSON parsing on a single
 * background thread and reports back on the main thread. Import always applies
 * routes before settings (BackupService ordering).
 */
public final class BackupCoordinator {
    /** Hard cap for reading a picked backup file, protecting against absurd files. */
    static final int MAX_BACKUP_BYTES = 64 * 1024 * 1024;

    public interface ExportCallback {
        void onExported();

        void onError(String message);
    }

    public interface ParseCallback {
        void onParsed(BackupService.PendingImport pending);

        void onError(String message);
    }

    public interface ApplyCallback {
        void onApplied(BackupService.ImportResult result);

        void onError(String message);
    }

    private final Context context;
    private final BackupService service;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public BackupCoordinator(Context context) {
        this.context = context.getApplicationContext();
        RouteTextStore routeTextStore = RouteModule.from(context).routeTextStore();
        SettingsSnapshotStore simulationStore = BackupSettingsStores.simulation(new SimulationPrefsStore(this.context));
        SettingsSnapshotStore defaultStore = BackupSettingsStores.defaults(this.context);
        this.service = new BackupService(routeTextStore, Arrays.asList(simulationStore, defaultStore));
    }

    public void export(Uri destination, ExportCallback callback) {
        executor.execute(() -> {
            try {
                String envelope = service.export();
                try (OutputStream outputStream = context.getContentResolver().openOutputStream(destination)) {
                    if (outputStream == null) {
                        throw new IOException("Unable to open destination");
                    }
                    outputStream.write(envelope.getBytes(StandardCharsets.UTF_8));
                    // openOutputStream is typed as OutputStream; fsync only when the
                    // platform hands us a real FileOutputStream.
                    if (outputStream instanceof java.io.FileOutputStream) {
                        ((java.io.FileOutputStream) outputStream).getFD().sync();
                    }
                }
                post(() -> callback.onExported());
            } catch (Exception exception) {
                post(() -> callback.onError(describe(exception)));
            }
        });
    }

    public void parse(Uri source, ParseCallback callback) {
        executor.execute(() -> {
            try {
                BackupService.PendingImport pending = service.parse(readText(source));
                post(() -> callback.onParsed(pending));
            } catch (Exception exception) {
                post(() -> callback.onError(describe(exception)));
            }
        });
    }

    public void apply(BackupService.PendingImport pending, ApplyCallback callback) {
        executor.execute(() -> {
            try {
                BackupService.ImportResult result = service.apply(pending);
                post(() -> callback.onApplied(result));
            } catch (Exception exception) {
                post(() -> callback.onError(describe(exception)));
            }
        });
    }

    private String readText(Uri source) throws IOException {
        try (InputStream inputStream = context.getContentResolver().openInputStream(source)) {
            if (inputStream == null) {
                throw new IOException("Unable to open backup file");
            }
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;
            while ((length = inputStream.read(buffer)) != -1) {
                if (outputStream.size() + length > MAX_BACKUP_BYTES) {
                    throw new IOException("Backup file exceeds the 64 MiB limit");
                }
                outputStream.write(buffer, 0, length);
            }
            return outputStream.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void post(Runnable runnable) {
        mainHandler.post(runnable);
    }

    private static String describe(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isEmpty() ? exception.getClass().getSimpleName() : message;
    }
}
