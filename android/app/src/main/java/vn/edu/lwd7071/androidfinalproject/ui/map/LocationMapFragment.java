package vn.edu.lwd7071.androidfinalproject.ui.map;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.google.android.material.snackbar.Snackbar;
import java.util.Locale;
import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Point;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentLocationMapBinding;

/** Displays a shared location on OpenFreeMap and can open it in an external maps app. */
public final class LocationMapFragment extends Fragment {
    private static final String MAP_STYLE = "https://tiles.openfreemap.org/styles/liberty";
    private static final String MAP_STATE = "locationMapState";
    private static final String MARKER_SOURCE = "convo-location";
    private static final double DEFAULT_ZOOM = 15;

    private FragmentLocationMapBinding binding;
    private MapView mapView;
    private boolean markerReady;
    private final Runnable mapTimeout = this::showFallback;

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
        if (isValidCoordinates(lat, lng)) {
            attachMap(lat, lng, savedInstanceState == null ? null : savedInstanceState.getBundle(MAP_STATE));
        }
    }

    private void attachMap(double lat, double lng, @Nullable Bundle mapState) {
        try {
            MapLibre.getInstance(requireContext().getApplicationContext());
            MapView view = new MapView(requireContext());
            view.onCreate(mapState);
            mapView = view;
            view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            binding.locationMapContainer.addView(view, 0);
            binding.locationMapHint.setText(R.string.location_map_loading);
            binding.getRoot().postDelayed(mapTimeout, 12_000);
            view.addOnDidFailLoadingMapListener(error -> {
                if (mapView == view) showFallback();
            });
            view.addOnDidFinishRenderingMapListener(fully -> {
                if (mapView != view || !markerReady || !fully) return;
                binding.getRoot().removeCallbacks(mapTimeout);
                binding.locationMapFallback.setVisibility(View.GONE);
                view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
            });
            view.getMapAsync(map -> {
                if (mapView != view) return;
                if (mapState == null) {
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(lat, lng), DEFAULT_ZOOM));
                }
                map.getUiSettings().setAttributionEnabled(true);
                map.setStyle(new Style.Builder().fromUri(MAP_STYLE), style -> {
                    if (mapView != view) return;
                    style.addSource(new GeoJsonSource(MARKER_SOURCE, Point.fromLngLat(lng, lat)));
                    style.addLayer(new CircleLayer("convo-location-marker", MARKER_SOURCE).withProperties(
                            PropertyFactory.circleColor(Color.rgb(25, 106, 203)),
                            PropertyFactory.circleRadius(8f),
                            PropertyFactory.circleStrokeWidth(3f),
                            PropertyFactory.circleStrokeColor(Color.WHITE)));
                    markerReady = true;
                });
            });
        } catch (RuntimeException | LinkageError unavailable) {
            showFallback();
        }
    }

    private void showFallback() {
        if (binding == null) return;
        binding.getRoot().removeCallbacks(mapTimeout);
        binding.locationMapHint.setText(R.string.location_map_fallback_hint);
        binding.locationMapFallback.setVisibility(View.VISIBLE);
        if (mapView != null) {
            mapView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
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

    @Override public void onStart() {
        super.onStart();
        if (mapView != null) mapView.onStart();
    }

    @Override public void onResume() {
        super.onResume();
        if (mapView != null) mapView.onResume();
    }

    @Override public void onPause() {
        if (mapView != null) mapView.onPause();
        super.onPause();
    }

    @Override public void onStop() {
        if (mapView != null) mapView.onStop();
        super.onStop();
    }

    @Override public void onLowMemory() {
        super.onLowMemory();
        if (mapView != null) mapView.onLowMemory();
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        if (mapView != null) {
            Bundle mapState = new Bundle();
            mapView.onSaveInstanceState(mapState);
            state.putBundle(MAP_STATE, mapState);
        }
    }

    @Override public void onDestroyView() {
        binding.getRoot().removeCallbacks(mapTimeout);
        MapView oldMap = mapView;
        mapView = null;
        markerReady = false;
        if (oldMap != null) oldMap.onDestroy();
        binding = null;
        super.onDestroyView();
    }
}
