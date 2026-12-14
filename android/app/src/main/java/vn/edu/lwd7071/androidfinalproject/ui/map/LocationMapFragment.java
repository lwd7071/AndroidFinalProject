package vn.edu.lwd7071.androidfinalproject.ui.map;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.google.android.material.snackbar.Snackbar;
import java.util.Locale;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentLocationMapBinding;

/** Location viewer receiving coordinates via Safe Args with external Maps fallback (UI_SPEC §6.5). */
public final class LocationMapFragment extends Fragment {
    private FragmentLocationMapBinding binding;

    public LocationMapFragment() { super(R.layout.fragment_location_map); }

    @Override public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentLocationMapBinding.bind(view);
        var args = LocationMapFragmentArgs.fromBundle(requireArguments());
        double lat = args.getLatitude();
        double lng = args.getLongitude();
        String label = args.getLabel();

        binding.locationMapLabel.setText(label == null || label.trim().isEmpty()
                ? getString(R.string.chat_location_bubble) : label.trim());
        binding.locationMapCoords.setText(formatCoords(lat, lng));
        binding.locationOpenExternal.setOnClickListener(v -> openExternalMaps(lat, lng, label));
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
