package com.acooldog.toolbox.backup;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import androidx.annotation.StringRes;

import com.acooldog.toolbox.R;
import com.acooldog.toolbox.backup.data.BackupSettingsStores;
import com.acooldog.toolbox.backup.domain.BackupService;
import com.acooldog.toolbox.config.SimulationPrefsStore;
import com.acooldog.toolbox.route.presentation.RouteModule;
import com.elvishew.xlog.XLog;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.SyncFailedException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Runs backup I/O on a worker and delivers results on the main thread. */
public final class BackupCoordinator {
    static final int MAX_BACKUP_BYTES = 64 * 1024 * 1024;

    // Coordinators for different settings pages share the same on-device stores.
    private static final AtomicBoolean busy = new AtomicBoolean();

    public interface Callback<T> {
        void onSuccess(T result);

        void onError(@StringRes int message);
    }

    private interface Operation<T> {
        T run() throws IOException;
    }

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean shutdown = new AtomicBoolean();
    private BackupService service;

    public BackupCoordinator(Context context) {
        this.context = context.getApplicationContext();
    }

    private BackupService service() {
        if (service == null) {
            service = new BackupService(RouteModule.from(context).routeTextStore(), Arrays.asList(
                    BackupSettingsStores.simulation(new SimulationPrefsStore(context)),
                    BackupSettingsStores.defaults(context)));
        }
        return service;
    }

    public void export(Uri destination, Callback<Void> callback) {
        submit("export", R.string.setting_backup_export_failed, callback, () -> {
            java.io.File stage = java.io.File.createTempFile("backup-", ".tmp", context.getCacheDir());
            try {
                try (FileOutputStream file = new FileOutputStream(stage)) {
                    service().exportTo(file, MAX_BACKUP_BYTES);
                }
                writeBackup(destination, stage);
            } finally {
                stage.delete();
            }
            return null;
        });
    }

    public void parse(Uri source, Callback<BackupService.PendingImport> callback) {
        submit("parse", R.string.setting_backup_invalid_file, callback, () -> service().parse(readText(source)));
    }

    public void apply(BackupService.PendingImport pending, Callback<BackupService.ImportResult> callback) {
        submit("apply", R.string.setting_backup_import_failed, callback, () -> service().apply(pending));
    }

    public synchronized void shutdown() {
        if (shutdown.compareAndSet(false, true)) {
            // Finish any accepted write. Interrupting it can leave a partly imported backup.
            executor.shutdown();
        }
    }

    private synchronized <T> void submit(String name, @StringRes int failureMessage,
                                         Callback<T> callback, Operation<T> operation) {
        if (shutdown.get()) {
            mainHandler.post(() -> callback.onError(failureMessage));
            return;
        }
        if (!busy.compareAndSet(false, true)) {
            mainHandler.post(() -> callback.onError(R.string.setting_backup_already_busy));
            return;
        }
        executor.execute(() -> {
            Runnable completion;
            try {
                T result = operation.run();
                completion = () -> callback.onSuccess(result);
            } catch (Exception exception) {
                XLog.e("Backup " + name + " failed", exception);
                completion = () -> callback.onError(failureMessage);
            } finally {
                busy.set(false);
            }
            mainHandler.post(completion);
        });
    }

    private void writeBackup(Uri destination, java.io.File stage) throws IOException {
        OutputStream stream;
        boolean fallback = false;
        try {
            stream = context.getContentResolver().openOutputStream(destination, "wt");
        } catch (IOException | IllegalArgumentException | UnsupportedOperationException exception) {
            XLog.w("Backup provider rejected truncating mode; trying write mode", exception);
            stream = context.getContentResolver().openOutputStream(destination, "w");
            fallback = true;
        }
        if (stream == null) {
            throw new IOException("Unable to open backup destination");
        }
        try (OutputStream output = stream) {
            if (fallback) {
                truncateFallback(output);
            }
            java.nio.file.Files.copy(stage.toPath(), output);
            output.flush();
            if (output instanceof FileOutputStream) {
                try {
                    ((FileOutputStream) output).getFD().sync();
                } catch (SyncFailedException exception) {
                    XLog.w("Backup provider does not support file descriptor sync", exception);
                }
            }
        }
    }

    private static void truncateFallback(OutputStream output) throws IOException {
        if (!(output instanceof FileOutputStream)) {
            throw new IOException("Unable to verify truncation in backup write mode");
        }
        FileOutputStream file = (FileOutputStream) output;
        try {
            // Pipe-backed providers receive a fresh stream and cannot be truncated by the client.
            if (OsConstants.S_ISREG(Os.fstat(file.getFD()).st_mode)) {
                if (file.getChannel().position() != 0) {
                    throw new IOException("Cannot safely truncate a backup file segment");
                }
                file.getChannel().truncate(0);
            }
        } catch (ErrnoException exception) {
            throw new IOException("Unable to check backup destination", exception);
        }
    }

    private String readText(Uri source) throws IOException {
        try (InputStream input = context.getContentResolver().openInputStream(source)) {
            if (input == null) {
                throw new IOException("Unable to open backup file");
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;
            while ((length = input.read(buffer)) != -1) {
                if (output.size() + length > MAX_BACKUP_BYTES) {
                    throw new IOException("Backup file exceeds the 64 MiB limit");
                }
                output.write(buffer, 0, length);
            }
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(output.toByteArray())).toString();
        }
    }
}
