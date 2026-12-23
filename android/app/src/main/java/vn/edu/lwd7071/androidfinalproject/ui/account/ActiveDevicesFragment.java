package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.ArrayList;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.SecurityRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentActiveDevicesBinding;
import vn.edu.lwd7071.androidfinalproject.databinding.ItemActiveDeviceBinding;
import vn.edu.lwd7071.androidfinalproject.model.ActiveDevice;

/** Lists registered devices for the signed-in account and lets the user revoke other devices. */
public final class ActiveDevicesFragment extends Fragment {
    private FragmentActiveDevicesBinding binding;
    private SecurityRepository security;

    public ActiveDevicesFragment() {
        super(R.layout.fragment_active_devices);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentActiveDevicesBinding.bind(view);
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        security = container.security();

        var adapter = new DevicesAdapter(this::confirmRevoke);
        binding.recyclerActiveDevices.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerActiveDevices.setAdapter(adapter);

        if (security == null) {
            binding.textDevicesEmpty.setVisibility(View.VISIBLE);
            return;
        }

        security.observeActiveDevices().observe(getViewLifecycleOwner(), devices -> {
            if (binding == null) return;
            List<ActiveDevice> list = devices == null ? Collections.emptyList() : devices;
            adapter.submitList(new ArrayList<>(list));
            binding.textDevicesEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            binding.recyclerActiveDevices.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
        });
    }

    private void confirmRevoke(ActiveDevice device) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(device.deviceName())
                .setMessage(getString(R.string.active_device_revoke_confirm, device.deviceName()))
                .setPositiveButton(R.string.active_device_revoke, (dialog, which) -> {
                    if (security == null) return;
                    security.revokeDevice(device.deviceId(), result -> {
                        if (binding == null) return;
                        int msg = result instanceof ApiResult.Success<?>
                                ? R.string.active_device_revoked : R.string.safety_action_error;
                        Snackbar.make(binding.getRoot(), msg, Snackbar.LENGTH_SHORT).show();
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void onDestroyView() {
        if (binding != null) binding.recyclerActiveDevices.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }

    private static final class DevicesAdapter extends ListAdapter<ActiveDevice, DevicesAdapter.Holder> {
        private final java.util.function.Consumer<ActiveDevice> onRevoke;

        DevicesAdapter(java.util.function.Consumer<ActiveDevice> onRevoke) {
            super(new DiffUtil.ItemCallback<>() {
                @Override public boolean areItemsTheSame(@NonNull ActiveDevice oldItem, @NonNull ActiveDevice newItem) {
                    return oldItem.deviceId().equals(newItem.deviceId());
                }

                @Override public boolean areContentsTheSame(@NonNull ActiveDevice oldItem, @NonNull ActiveDevice newItem) {
                    return oldItem.equals(newItem);
                }
            });
            this.onRevoke = onRevoke;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            var itemBinding = ItemActiveDeviceBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false);
            return new Holder(itemBinding);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            ActiveDevice device = getItem(position);
            holder.binding.textDeviceName.setText(device.deviceName());
            String platform = device.platform().toUpperCase(Locale.ROOT);
            String timeText = device.lastActiveMs() > 0
                    ? DateUtils.getRelativeTimeSpanString(device.lastActiveMs(),
                            System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                    : "";
            holder.binding.textDeviceMeta.setText(timeText.isEmpty() ? platform : platform + " • " + timeText);
            holder.binding.textCurrentBadge.setVisibility(device.currentDevice() ? View.VISIBLE : View.GONE);
            holder.binding.buttonRevokeDevice.setVisibility(device.currentDevice() ? View.GONE : View.VISIBLE);
            holder.binding.buttonRevokeDevice.setOnClickListener(device.currentDevice() ? null : v -> onRevoke.accept(device));
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ItemActiveDeviceBinding binding;

            Holder(ItemActiveDeviceBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
