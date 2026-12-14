package com.acooldog.toolbox.route.presentation;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import com.acooldog.toolbox.route.domain.model.RoutePoint;
import com.acooldog.toolbox.route.domain.service.LocationSimulationGateway;
import com.acooldog.toolbox.service.ServiceGo;

/** One service binding per run session, independent of Activity recreation. */
final class ServiceGateway implements LocationSimulationGateway, ServiceConnection {
    private final Context context;
    private ServiceGo.ServiceGoBinder binder;
    private PendingMotion pending;
    private boolean bound;
    private boolean started;

    ServiceGateway(Context context) { this.context = context.getApplicationContext(); }

    void start(RoutePoint seed) {
        Intent intent = new Intent(context, ServiceGo.class)
                .putExtra(ServiceGo.LNG_MSG_ID, seed.getWgsLongitude())
                .putExtra(ServiceGo.LAT_MSG_ID, seed.getWgsLatitude())
                .putExtra(ServiceGo.ALT_MSG_ID, seed.getAltitude());
        pending = null;
        context.startForegroundService(intent);
        started = true;
        if (!bound) bound = context.bindService(intent, this, Context.BIND_AUTO_CREATE);
        if (!bound) throw new IllegalStateException("Could not bind location service");
    }

    void stop() {
        if (bound) context.unbindService(this);
        if (started) context.stopService(new Intent(context, ServiceGo.class));
        started = bound = false;
        binder = null;
        pending = null;
    }

    void reload() { if (binder != null) binder.reloadSimulationSettings(); }

    @Override public void onServiceConnected(ComponentName name, IBinder service) {
        if (!bound) return;
        binder = (ServiceGo.ServiceGoBinder) service;
        if (pending != null) {
            binder.setMotion(pending.longitude, pending.latitude, pending.altitude, pending.speed, pending.bearing);
            pending = null;
        }
    }

    @Override public void onServiceDisconnected(ComponentName name) { binder = null; }

    @Override public void pushLocation(double lng, double lat, double alt, float speed, float bearing) {
        if (binder != null) binder.setMotion(lng, lat, alt, speed, bearing);
        else pending = new PendingMotion(lng, lat, alt, speed, bearing);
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

}
