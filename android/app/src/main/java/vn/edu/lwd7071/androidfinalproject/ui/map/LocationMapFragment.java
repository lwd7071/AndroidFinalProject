package vn.edu.lwd7071.androidfinalproject.ui.map;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.material.snackbar.Snackbar;
import java.util.Locale;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentLocationMapBinding;

/** Location viewer with embedded Google Map when API key is configured and external Maps fallback (UI_SPEC §6.5). */
public final class LocationMapFragment extends Fragment {
    /** Request one location only after the caller has obtained foreground permission. */
    @android.annotation.SuppressLint("MissingPermission")
    public static com.google.android.gms.tasks.Task<android.location.Location> currentLocation(
            Context context, com.google.android.gms.tasks.CancellationToken token) {
        var request = new com.google.android.gms.location.CurrentLocationRequest.Builder()
                .setPriority(com.google.android.gms.location.Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                .setDurationMillis(15_000)
                .setMaxUpdateAgeMillis(10_000)
                .build();
        return com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(request, token);
    }

    private static final String MAP_TAG = "google_map";
    private static final String META_MAPS_KEY = "com.google.android.geo.API_KEY";
    private static final float DEFAULT_ZOOM = 15f;

    private FragmentLocationMapBinding binding;

    public LocationMapFragment() { super(R.layout.fragment_location_map); }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentLocationMapBinding.bind(view);
        var args = LocationMapFragmentArgs.fromBundle(requireArguments());
        double lat = args.getLatitude();
        double lng = args.getLongitude();
        String label = args.getLabel();
        String displayLabel = label == null || label.trim().isEmpty()
                ? getString(R.string.chat_location_bubble) : label.trim();

        binding.locationMapLabel.setText(displayLabel);
        binding.locationMapCoords.setText(formatCoords(lat, lng));
        binding.locationOpenExternal.setOnClickListener(v -> openExternalMaps(lat, lng, label));
        maybeAttachMap(lat, lng, displayLabel);
    }

    private void maybeAttachMap(double lat, double lng, String displayLabel) {
        if (!isValidCoordinates(lat, lng) || !canRenderEmbeddedMap(requireContext())) {
            return;
        }
        try {
            var fm = getChildFragmentManager();
            SupportMapFragment mapFragment = (SupportMapFragment) fm.findFragmentByTag(MAP_TAG);
            if (mapFragment == null) {
                mapFragment = SupportMapFragment.newInstance();
                fm.beginTransaction()
                        .replace(R.id.location_map_container, mapFragment, MAP_TAG)
                        .commit();
            }
            // Hide fallback card once embedded map is attached.
            binding.locationMapFallback.setVisibility(View.GONE);
            mapFragment.getMapAsync(googleMap -> {
                if (binding == null) return;
                LatLng target = new LatLng(lat, lng);
                googleMap.clear();
                googleMap.addMarker(new MarkerOptions().position(target).title(displayLabel));
                googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(target, DEFAULT_ZOOM));
                googleMap.getUiSettings().setZoomControlsEnabled(true);
                googleMap.getUiSettings().setMapToolbarEnabled(true);
            });
        } catch (RuntimeException ignored) {
            if (binding != null) binding.locationMapFallback.setVisibility(View.VISIBLE);
        }
    }

    private static boolean canRenderEmbeddedMap(Context context) {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) != ConnectionResult.SUCCESS) {
            return false;
        }
        try {
            var appInfo = context.getPackageManager()
                    .getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA);
            Bundle meta = appInfo.metaData;
            return meta != null && hasValidApiKey(meta.getString(META_MAPS_KEY));
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        }
    }

    static boolean hasValidApiKey(@Nullable String apiKey) {
        if (apiKey == null) return false;
        String trimmed = apiKey.trim();
        return !trimmed.isEmpty() && !trimmed.equalsIgnoreCase("YOUR_API_KEY");
    }

    static boolean isValidCoordinates(double lat, double lng) {
        return !Double.isNaN(lat) && !Double.isNaN(lng)
                && lat >= -90.0 && lat <= 90.0
                && lng >= -180.0 && lng <= 180.0;
    }

    static String formatCoords(double lat, double lng) {
        return String.format(Locale.US, "%.5f, %.5f", lat, lng);
    }

    private void openExternalMaps(double lat, double lng, @Nullable String label) {
        String encodedLabel = label == null || label.trim().isEmpty()
                ? "" : "(" + Uri.encode(label.trim()) + ")";
        Uri geo = Uri.parse(String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f%s",
                lat, lng, lat, lng, encodedLabel));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, geo));
        } catch (ActivityNotFoundException missing) {
            if (binding != null) {
                Snackbar.make(binding.getRoot(), R.string.chat_map_unavailable, Snackbar.LENGTH_SHORT).show();
            }
        }
    }

    @Override public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
