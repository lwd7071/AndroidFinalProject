package vn.edu.lwd7071.androidfinalproject.ui.contacts;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.snackbar.Snackbar;

import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.data.repository.UserRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentUserProfileBinding;
import vn.edu.lwd7071.androidfinalproject.model.User;

public final class UserProfileFragment extends Fragment {
    private FragmentUserProfileBinding binding;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentUserProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        String userId = UserProfileFragmentArgs.fromBundle(requireArguments()).getUserId();
        var container = ((ChatApplication) requireActivity().getApplication()).container();
        UserRepository repository = container.userRepository();
        UserProfileViewModel model = new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @NonNull
            @Override
            public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
                return modelClass.cast(new UserProfileViewModel(repository, userId));
            }
        }).get(UserProfileViewModel.class);
        binding.buttonBack.setOnClickListener(v -> NavHostFragment.findNavController(this).popBackStack());
        binding.buttonMessage.setOnClickListener(v -> {
            var conversations = container.chat();
            if (conversations == null) {
                NavHostFragment.findNavController(this).navigate(UserProfileFragmentDirections.actionUserProfileToChat());
                return;
            }
            binding.buttonMessage.setEnabled(false);
            model.openChat(conversations, result -> {
                if (binding == null) return;
                binding.buttonMessage.setEnabled(true);
                var nav = NavHostFragment.findNavController(this);
                if (nav.getCurrentDestination() == null || nav.getCurrentDestination().getId() != R.id.userProfileFragment) return;
                if (result instanceof ApiResult.Success<String> success) {
                    nav.navigate(UserProfileFragmentDirections.actionUserProfileToDirect(success.value()));
                } else Snackbar.make(binding.getRoot(), R.string.chat_action_error, Snackbar.LENGTH_SHORT).show();
            });
        });
        model.state().observe(getViewLifecycleOwner(), this::render);
    }

    private void render(UiState<User> state) {
        binding.progressProfile.setVisibility(state instanceof UiState.Loading ? View.VISIBLE : View.GONE);
        binding.profileError.setVisibility(state instanceof UiState.Error ? View.VISIBLE : View.GONE);
        binding.profileContent.setVisibility(state instanceof UiState.Content ? View.VISIBLE : View.GONE);
        if (state instanceof UiState.Content<?> content) {
            User user = (User) content.data();
            String name = user.displayName();
            String phone = user.phone() == null ? "" : user.phone().trim();
            vn.edu.lwd7071.androidfinalproject.ui.AvatarImage.bind(binding.textProfileAvatar, user.avatarUrl());
            binding.textProfileName.setText(name);
            binding.textProfilePhone.setText(phone);
            binding.textProfilePhone.setVisibility(phone.isEmpty() ? View.GONE : View.VISIBLE);
            binding.buttonCall.setVisibility(phone.isEmpty() ? View.GONE : View.VISIBLE);
            binding.buttonCall.setOnClickListener(phone.isEmpty() ? null : v -> dial(phone));
        }
    }

    private void dial(String phone) {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone)));
        } catch (ActivityNotFoundException missing) {
            if (binding != null) {
                Snackbar.make(binding.getRoot(), R.string.call_unavailable, Snackbar.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onDestroyView() {
        binding = null;
        super.onDestroyView();
    }
}
