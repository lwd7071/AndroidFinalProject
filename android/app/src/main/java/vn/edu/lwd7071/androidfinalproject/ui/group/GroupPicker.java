package vn.edu.lwd7071.androidfinalproject.ui.group;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.ArrayAdapter;
import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentGroupPickerBinding;
import vn.edu.lwd7071.androidfinalproject.ui.chat.ChatFragmentArgs;
import vn.edu.lwd7071.androidfinalproject.ui.inbox.ConversationListFragment;

abstract class GroupPicker extends GroupScreen {
    private FragmentGroupPickerBinding binding;
    private final Set<String> selected = new LinkedHashSet<>();
    private List<GroupActions.Person> people = java.util.Collections.emptyList();
    private List<GroupActions.Person> matches = java.util.Collections.emptyList();
    private String groupId;
    private String requestId;
    private boolean busy;

    GroupPicker() { super(R.layout.fragment_group_picker); }
    abstract boolean createsGroup();

    @Override public void onViewCreated(@NonNull View view, Bundle saved) {
        if (!BuildConfig.DEMO_INBOX) { nav().popBackStack(); return; }
        binding = FragmentGroupPickerBinding.bind(view);
        if (!createsGroup()) groupId = requireArguments().getString("conversationId");
        if (requestId == null) requestId = saved == null ? "demo-group-" + UUID.randomUUID() : saved.getString("requestId");
        if (saved != null && saved.getStringArrayList("members") != null) selected.addAll(saved.getStringArrayList("members"));
        binding.groupNameField.setVisibility(createsGroup() ? View.VISIBLE : View.GONE);
        binding.groupSubmit.setText(createsGroup() ? R.string.group_create : R.string.group_add);
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { render(); }
            @Override public void afterTextChanged(Editable text) {}
        };
        binding.groupNameInput.addTextChangedListener(watcher);
        binding.groupSearch.addTextChangedListener(watcher);
        binding.groupChoices.setOnItemClickListener((list, item, position, unused) -> {
            String id = matches.get(position).id();
            if (!selected.add(id)) selected.remove(id);
            render();
        });
        binding.groupSubmit.setOnClickListener(v -> submit());
        render();
        run(store -> {
            if (!createsGroup() && !store.group(groupId).admin()) throw new IllegalStateException();
            return store.contacts(groupId);
        }, contacts -> {
            people = contacts;
            render();
        }, () -> {});
    }

    private void render() {
        String query = binding.groupSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        var filtered = new ArrayList<GroupActions.Person>();
        var names = new ArrayList<String>();
        var selectedNames = new ArrayList<String>();
        for (var person : people) {
            if (selected.contains(person.id())) selectedNames.add(person.name());
            if (person.name().toLowerCase(Locale.ROOT).contains(query)) {
                filtered.add(person);
                names.add(person.name());
            }
        }
        matches = filtered;
        binding.groupChoices.setAdapter(new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_list_item_multiple_choice, names));
        binding.groupChoices.clearChoices();
        for (int i = 0; i < filtered.size(); i++)
            binding.groupChoices.setItemChecked(i, selected.contains(filtered.get(i).id()));
        binding.groupSelection.setText(selectedNames.isEmpty() ? getString(R.string.group_no_selection)
                : getString(R.string.group_selection, String.join(", ", selectedNames)));
        binding.groupPickerEmpty.setText(query.isEmpty() ? R.string.group_no_contacts : R.string.contacts_no_matches);
        binding.groupPickerEmpty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        binding.groupSubmit.setEnabled(!busy && (createsGroup()
                ? selected.size() >= 2 && !binding.groupNameInput.getText().toString().trim().isEmpty()
                : !selected.isEmpty()));
    }

    private void submit() {
        if (busy) return;
        busy = true;
        render();
        String name = binding.groupNameInput.getText().toString();
        var members = new LinkedHashSet<>(selected);
        run(store -> {
            if (createsGroup()) return store.create(requestId, name, members);
            store.add(groupId, members);
            return groupId;
        }, id -> {
            busy = false;
            var navigation = nav();
            if (!createsGroup()) {
                navigation.popBackStack();
            } else if (getResources().getConfiguration().smallestScreenWidthDp >= 600) {
                navigation.getBackStackEntry(R.id.inboxFragment).getSavedStateHandle()
                        .set(ConversationListFragment.OPEN_CONVERSATION_RESULT, id);
                navigation.popBackStack(R.id.inboxFragment, false);
            } else {
                navigation.popBackStack();
                navigation.navigate(R.id.inboxChatFragment, new ChatFragmentArgs.Builder(id).build().toBundle());
            }
        }, () -> {
            busy = false;
            render();
        });
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        state.putString("requestId", requestId);
        state.putStringArrayList("members", new ArrayList<>(selected));
        super.onSaveInstanceState(state);
    }

    @Override public void onDestroyView() {
        busy = false;
        binding = null;
        super.onDestroyView();
    }
}
