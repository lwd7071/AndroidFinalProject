package vn.edu.lwd7071.androidfinalproject.ui.contacts;

import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.Collections;
import java.util.List;

import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.ChatApplication;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.UiState;
import vn.edu.lwd7071.androidfinalproject.data.repository.UserRepository;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentContactsBinding;
import vn.edu.lwd7071.androidfinalproject.model.Contact;

public final class ContactsFragment extends Fragment {
    private FragmentContactsBinding binding;
    private ContactsViewModel model;
    private ConnectivityManager connectivity;
    private ConnectivityManager.NetworkCallback networkCallback;
    private MaterialToolbar toolbar;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentContactsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        UserRepository repository = ((ChatApplication) requireActivity().getApplication())
                .container().userRepository();
        model = new ViewModelProvider(this, new ViewModelProvider.Factory() {
            @NonNull
            @Override
            public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
                return modelClass.cast(new ContactsViewModel(repository));
            }
        }).get(ContactsViewModel.class);
        ContactsAdapter adapter = new ContactsAdapter(contact -> NavHostFragment.findNavController(this)
                .navigate(ContactsFragmentDirections.actionContactsToUserProfile(contact.user().uid())));
        binding.recyclerContacts.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerContacts.setAdapter(adapter);
        binding.buttonEmptyAddContact.setOnClickListener(v -> NavHostFragment.findNavController(this)
                .navigate(ContactsFragmentDirections.actionContactsToAddContact()));
        View toolbarView = requireActivity().findViewById(R.id.toolbar);
        toolbar = toolbarView instanceof MaterialToolbar ? (MaterialToolbar) toolbarView : null;
        if (toolbar != null) {
            // MainActivity không gọi setSupportActionBar nên gắn menu trực tiếp vào MaterialToolbar.
            toolbar.getMenu().clear();
            toolbar.inflateMenu(R.menu.contacts_toolbar);
            toolbar.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == R.id.action_contacts_more) {
                    showActionsMenu(toolbar);
                    return true;
                }
                return false;
            });
        }
        binding.inputSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                model.setQuery(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        model.state().observe(getViewLifecycleOwner(), state -> render(state, adapter));
    }

    private void showActionsMenu(@NonNull MaterialToolbar hostToolbar) {
        View anchor = hostToolbar.findViewById(R.id.action_contacts_more);
        PopupMenu popup = new PopupMenu(requireContext(), anchor != null ? anchor : hostToolbar, Gravity.END);
        popup.getMenuInflater().inflate(R.menu.contacts_actions_popup, popup.getMenu());
        boolean canCreateGroup = BuildConfig.DEMO_INBOX || !BuildConfig.MESSAGE_API_BASE_URL.trim().isEmpty();
        MenuItem createGroupItem = popup.getMenu().findItem(R.id.action_create_group);
        if (createGroupItem != null) {
            createGroupItem.setVisible(canCreateGroup);
        }
        MenuItem joinGroupItem = popup.getMenu().findItem(R.id.action_join_group);
        if (joinGroupItem != null) {
            joinGroupItem.setVisible(!BuildConfig.DEMO_INBOX && !BuildConfig.MESSAGE_API_BASE_URL.trim().isEmpty());
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Ép hiện icon trong PopupMenu và tint theo theme sáng/tối.
            popup.setForceShowIcon(true);
            int iconColor = ContextCompat.getColor(requireContext(), R.color.convo_text);
            Menu menu = popup.getMenu();
            for (int i = 0; i < menu.size(); i++) {
                MenuItem menuItem = menu.getItem(i);
                if (!menuItem.isVisible()) continue;
                Drawable icon = menuItem.getIcon();
                if (icon != null) {
                    Drawable tinted = DrawableCompat.wrap(icon.mutate());
                    DrawableCompat.setTint(tinted, iconColor);
                    menuItem.setIcon(tinted);
                }
            }
        }
        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == R.id.action_add_contact) {
                NavHostFragment.findNavController(this)
                        .navigate(ContactsFragmentDirections.actionContactsToAddContact());
                return true;
            }
            if (id == R.id.action_create_group) {
                NavHostFragment.findNavController(this).navigate(R.id.createGroupFragment);
                return true;
            }
            if (id == R.id.action_join_group) {
                showJoinGroupDialog();
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void showJoinGroupDialog() {
        var field = new com.google.android.material.textfield.TextInputLayout(requireContext());
        field.setHint(getString(R.string.group_join_code_hint));
        int pad = getResources().getDimensionPixelSize(R.dimen.spacing_16);
        field.setPadding(pad, pad / 2, pad, 0);
        var input = new com.google.android.material.textfield.TextInputEditText(field.getContext());
        input.setSingleLine(true);
        field.addView(input);
        var dialog = new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.group_join_by_code)
                .setView(field)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String code = String.valueOf(input.getText()).trim().toUpperCase(java.util.Locale.US);
                    if (!code.matches("[A-Z2-9]{8}")) {
                        field.setError(getString(R.string.group_join_invalid));
                        return;
                    }
                    field.setError(null);
                    v.setEnabled(false);
                    var container = ((ChatApplication) requireActivity().getApplication()).container();
                    container.executors().networkIO().execute(() -> {
                        try {
                            String groupId = vn.edu.lwd7071.androidfinalproject.ui.group.RemoteGroups
                                    .joinByCode(container.auth(), code);
                            if (container.chat() != null) container.chat().syncAll(null);
                            container.executors().mainThread().execute(() -> {
                                dialog.dismiss();
                                if (binding == null) return;
                                var args = new vn.edu.lwd7071.androidfinalproject.ui.chat.ChatFragmentArgs.Builder(groupId)
                                        .build().toBundle();
                                NavHostFragment.findNavController(this).navigate(R.id.inboxChatFragment, args);
                            });
                        } catch (RuntimeException error) {
                            container.executors().mainThread().execute(() -> {
                                v.setEnabled(true);
                                field.setError(getString(R.string.group_join_failed));
                            });
                        }
                    });
                }));
        dialog.show();
    }

    @Override
    public void onStart() {
        super.onStart();
        connectivity = requireContext().getSystemService(ConnectivityManager.class);
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(@NonNull Network network) { updateConnection(); }
            @Override public void onLost(@NonNull Network network) { updateConnection(); }
            @Override public void onCapabilitiesChanged(@NonNull Network network,
                    @NonNull NetworkCapabilities capabilities) { updateConnection(); }
        };
        connectivity.registerDefaultNetworkCallback(networkCallback);
        updateConnection();
    }

    private void updateConnection() {
        if (binding == null || connectivity == null) return;
        NetworkCapabilities capabilities = connectivity.getNetworkCapabilities(
                connectivity.getActiveNetwork());
        boolean offline = capabilities == null
                || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        binding.getRoot().post(() -> {
            if (binding != null && model != null) model.setOffline(offline);
        });
    }

    @Override
    public void onStop() {
        if (connectivity != null && networkCallback != null) {
            connectivity.unregisterNetworkCallback(networkCallback);
            networkCallback = null;
        }
        super.onStop();
    }

    private void render(UiState<List<Contact>> state, ContactsAdapter adapter) {
        boolean loading = state instanceof UiState.Loading;
        binding.progressContacts.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.textOffline.setVisibility(state instanceof UiState.Stale ? View.VISIBLE : View.GONE);
        List<Contact> rows = Collections.emptyList();
        if (state instanceof UiState.Content<?> content) {
            rows = contacts(content.data());
        } else if (state instanceof UiState.Stale<?> stale) {
            rows = contacts(stale.data());
        }
        adapter.submitList(rows);
        boolean empty = !loading && rows.isEmpty();
        boolean hasQuery = binding.inputSearch.getText() != null
                && binding.inputSearch.getText().length() > 0;
        boolean error = state instanceof UiState.Error;
        binding.emptyContactsGroup.setVisibility(empty ? View.VISIBLE : View.GONE);
        binding.recyclerContacts.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) {
            binding.textEmpty.setText(error
                    ? R.string.contact_unavailable
                    : hasQuery ? R.string.contacts_no_matches : R.string.contacts_empty);
            binding.buttonEmptyAddContact.setVisibility(!error && !hasQuery ? View.VISIBLE : View.GONE);
        } else {
            binding.buttonEmptyAddContact.setVisibility(View.GONE);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Contact> contacts(Object data) {
        return (List<Contact>) data;
    }

    @Override
    public void onDestroyView() {
        // Xóa menu khỏi toolbar dùng chung để không rò sang màn khác.
        if (toolbar != null) {
            toolbar.getMenu().clear();
            toolbar.setOnMenuItemClickListener(null);
            toolbar = null;
        }
        binding.recyclerContacts.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }
}
