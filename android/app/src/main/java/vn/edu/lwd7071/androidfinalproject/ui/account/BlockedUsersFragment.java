package vn.edu.lwd7071.androidfinalproject.ui.account;

import android.os.Bundle;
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
import java.util.ArrayList;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.SecurityRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentBlockedUsersBinding;
import vn.edu.lwd7071.androidfinalproject.databinding.ItemBlockedUserBinding;
import vn.edu.lwd7071.androidfinalproject.model.User;
import vn.edu.lwd7071.androidfinalproject.ui.AvatarImage;

/** Displays users blocked by the signed-in account and lets the user unblock them. */
public final class BlockedUsersFragment extends Fragment {
    private FragmentBlockedUsersBinding binding;
    private SecurityRepository security;

    public BlockedUsersFragment() {
        super(R.layout.fragment_blocked_users);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        binding = FragmentBlockedUsersBinding.bind(view);
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        security = container.security();

        var adapter = new BlockedAdapter(this::confirmUnblock);
        binding.recyclerBlockedUsers.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerBlockedUsers.setAdapter(adapter);

        if (security == null) {
            binding.textBlockedEmpty.setVisibility(View.VISIBLE);
            return;
        }

        security.observeBlockedUsers().observe(getViewLifecycleOwner(), users -> {
            if (binding == null) return;
            List<User> list = users == null ? Collections.emptyList() : users;
            adapter.submitList(new ArrayList<>(list));
            binding.textBlockedEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
            binding.recyclerBlockedUsers.setVisibility(list.isEmpty() ? View.GONE : View.VISIBLE);
        });
    }

    private void confirmUnblock(User user) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.unblock_confirm_title, user.displayName()))
                .setMessage(R.string.unblock_confirm_message)
                .setPositiveButton(R.string.unblock_user, (dialog, which) -> {
                    if (security == null) return;
                    security.unblockUser(user.uid(), result -> {
                        if (binding == null) return;
                        int msg = result instanceof ApiResult.Success<?>
                                ? R.string.user_unblocked_notice : R.string.safety_action_error;
                        Snackbar.make(binding.getRoot(), msg, Snackbar.LENGTH_SHORT).show();
                    });
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void onDestroyView() {
        if (binding != null) binding.recyclerBlockedUsers.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }

    private static final class BlockedAdapter extends ListAdapter<User, BlockedAdapter.Holder> {
        private final java.util.function.Consumer<User> onUnblock;

        BlockedAdapter(java.util.function.Consumer<User> onUnblock) {
            super(new DiffUtil.ItemCallback<>() {
                @Override public boolean areItemsTheSame(@NonNull User oldItem, @NonNull User newItem) {
                    return oldItem.uid().equals(newItem.uid());
                }

                @Override public boolean areContentsTheSame(@NonNull User oldItem, @NonNull User newItem) {
                    return oldItem.equals(newItem);
                }
            });
            this.onUnblock = onUnblock;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            var itemBinding = ItemBlockedUserBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false);
            return new Holder(itemBinding);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            User user = getItem(position);
            AvatarImage.bind(holder.binding.imageAvatar, user.avatarUrl());
            holder.binding.textName.setText(user.displayName());
            holder.binding.buttonUnblock.setOnClickListener(v -> onUnblock.accept(user));
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final ItemBlockedUserBinding binding;

            Holder(ItemBlockedUserBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
