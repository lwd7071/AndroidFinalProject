package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationListenerCompat;
import androidx.core.location.LocationManagerCompat;
import androidx.core.location.LocationRequestCompat;
import com.google.android.gms.location.CurrentLocationRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import java.util.function.Consumer;

final class ChatLocationLookup {
    private static final long MAX_FIX_AGE_MS = 15_000;
    private static final long APPROXIMATE_WAIT_MS = 30_000;
    private static final long PRECISE_WAIT_MS = 45_000;

    private final Context context;
    private final boolean precise;
    private final Consumer<Location> result;
    private final LocationManager manager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CancellationTokenSource playServices = new CancellationTokenSource();
    private final Runnable timeout = () -> finish(null);
    private final LocationListenerCompat listener = this::onLocation;
    private boolean finished;

    ChatLocationLookup(Context context, boolean precise, Consumer<Location> result) {
        this.context = context;
        this.precise = precise;
        this.result = result;
        manager = context.getSystemService(LocationManager.class);
    }

    @SuppressLint("MissingPermission")
    void start() {
        if (!LocationManagerCompat.isLocationEnabled(manager)) {
            finish(null);
            return;
        }
        long waitMs = precise ? PRECISE_WAIT_MS : APPROXIMATE_WAIT_MS;
        handler.postDelayed(timeout, waitMs);
        var request = new CurrentLocationRequest.Builder()
                .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMaxUpdateAgeMillis(MAX_FIX_AGE_MS)
                .setDurationMillis(waitMs)
                .build();
        // The platform sources remain active if Google Play Services cannot get a fix.
        try {
            LocationServices.getFusedLocationProviderClient(context)
                    .getCurrentLocation(request, playServices.getToken())
                    .addOnSuccessListener(ContextCompat.getMainExecutor(context), this::onLocation);
        } catch (IllegalStateException | SecurityException unavailable) {
            // Platform providers below are still available.
        }
        var updates = new LocationRequestCompat.Builder(1_000)
                .setDurationMillis(waitMs)
                .setQuality(precise ? LocationRequestCompat.QUALITY_HIGH_ACCURACY
                        : LocationRequestCompat.QUALITY_BALANCED_POWER_ACCURACY)
                .build();
        requestUpdates("fused", updates);
        requestUpdates(LocationManager.NETWORK_PROVIDER, updates);
        if (precise) requestUpdates(LocationManager.GPS_PROVIDER, updates);
    }

    @SuppressLint("MissingPermission")
    private void requestUpdates(String provider, LocationRequestCompat updates) {
        if (!manager.isProviderEnabled(provider)) return;
        try {
            LocationManagerCompat.requestLocationUpdates(manager, provider, updates,
                    ContextCompat.getMainExecutor(context), listener);
        } catch (IllegalArgumentException | SecurityException unavailable) {
            // The provider or permission can change between the check and registration.
        }
    }

    private void onLocation(Location location) {
        if (location == null || finished) return;
        long ageMs = (SystemClock.elapsedRealtimeNanos() - location.getElapsedRealtimeNanos()) / 1_000_000;
        if (ageMs >= 0 && ageMs <= MAX_FIX_AGE_MS) finish(location);
    }

    void cancel() {
        if (finished) return;
        finished = true;
        handler.removeCallbacks(timeout);
        playServices.cancel();
        try {
            LocationManagerCompat.removeUpdates(manager, listener);
        } catch (SecurityException revoked) {
            // Android stops delivering updates when location permission is revoked.
        }
    }

    private void finish(Location location) {
        if (finished) return;
        cancel();
        result.accept(location);
    }
}
