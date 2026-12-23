package vn.edu.lwd7071.androidfinalproject.ui.group;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.view.ViewCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.function.Consumer;
import vn.edu.lwd7071.androidfinalproject.BuildConfig;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.databinding.FragmentGroupInfoBinding;

public final class GroupInfoFragment extends GroupScreen {
    private FragmentGroupInfoBinding binding;
    private String id;
    private boolean busy;

    public GroupInfoFragment() { super(R.layout.fragment_group_info); }

    @Override public void onViewCreated(@NonNull View view, Bundle saved) {
        binding = FragmentGroupInfoBinding.bind(view);
        ViewCompat.setAccessibilityHeading(binding.groupInfoTitle, true);
        id = requireArguments().getString("conversationId");
    }

    @Override public void onResume() {
        super.onResume();
        if (binding != null) reload();
    }

    private void reload() {
        run(store -> store.group(id), this::render, () -> nav().popBackStack(R.id.inboxFragment, false));
    }

    private void render(GroupActions.Group group) {
        binding.groupInfoTitle.setText(group.name());
        binding.groupInfoCount.setText(getString(R.string.group_members_count, group.members().size()));
        binding.groupMembers.removeAllViews();
        for (var person : group.members()) {
            var row = new LinearLayout(requireContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            var label = new TextView(requireContext());
            label.setText(person.admin() ? getString(R.string.group_admin_label, person.name()) : person.name());
            label.setMinHeight((int) (48 * getResources().getDisplayMetrics().density));
            label.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            if (group.admin() && !person.self()) {
                var remove = new MaterialButton(requireContext(), null, androidx.appcompat.R.attr.borderlessButtonStyle);
                remove.setText(R.string.group_remove);
                remove.setContentDescription(getString(R.string.group_remove_member, person.name()));
                remove.setOnClickListener(v -> confirm(getString(R.string.group_remove_member, person.name()),
                        store -> store.remove(id, person.id()), this::reload));
                row.addView(remove);
                if (!person.admin() && !BuildConfig.DEMO_INBOX) {
                    var promote = new MaterialButton(requireContext(), null, androidx.appcompat.R.attr.borderlessButtonStyle);
                    promote.setText(R.string.group_promote);
                    promote.setOnClickListener(v -> confirm(getString(R.string.group_promote_member, person.name()),
                            store -> store.promote(id, person.id()), this::reload));
                    row.addView(promote);
                }
            }
            binding.groupMembers.addView(row);
        }
        binding.groupAddMembers.setVisibility(group.admin() ? View.VISIBLE : View.GONE);
        binding.groupRename.setVisibility(group.admin() ? View.VISIBLE : View.GONE);
        binding.groupInvite.setVisibility(group.admin() && !BuildConfig.DEMO_INBOX ? View.VISIBLE : View.GONE);
        binding.groupLeave.setVisibility(View.VISIBLE);
        binding.groupAddMembers.setOnClickListener(v -> nav().navigate(
                R.id.addMemberFragment, GroupInfoFragmentArgs.fromBundle(requireArguments()).toBundle()));
        binding.groupRename.setOnClickListener(v -> rename(group.name()));
        binding.groupInvite.setOnClickListener(v -> openInviteDialog(false));
        binding.groupLeave.setOnClickListener(v -> confirm(getString(R.string.group_leave_confirmation, group.name()),
                store -> store.leave(id), () -> nav().popBackStack(R.id.inboxFragment, false)));
    }

    private void openInviteDialog(boolean rotate) {
        run(store -> rotate ? store.revokeInvite(id) : store.inviteCode(id), code -> {
            if (binding == null) return;
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.group_invite_code)
                    .setMessage(getString(R.string.group_invite_code_message, code))
                    .setPositiveButton(R.string.chat_copy, (d, w) -> {
                        var clipboard = requireContext().getSystemService(android.content.ClipboardManager.class);
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                                getString(R.string.group_invite_code), code));
                        com.google.android.material.snackbar.Snackbar.make(
                                binding.getRoot(), R.string.chat_copied,
                                com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
                    })
                    .setNeutralButton(R.string.group_invite_rotate, (d, w) -> openInviteDialog(true))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        }, () -> {
            if (binding != null) {
                com.google.android.material.snackbar.Snackbar.make(
                        binding.getRoot(), R.string.chat_action_error,
                        com.google.android.material.snackbar.Snackbar.LENGTH_SHORT).show();
            }
        });
    }

    private void rename(String current) {
        var field = new TextInputLayout(requireContext());
        field.setHint(getString(R.string.group_name));
        var input = new TextInputEditText(field.getContext());
        input.setSingleLine(true);
        input.setText(current);
        field.addView(input);
        var dialog = new MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.group_rename)
                .setView(field).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) { field.setError(getString(R.string.group_name_required)); return; }
                    mutate(store -> store.rename(id, name), () -> { dialog.dismiss(); reload(); });
                }));
        dialog.show();
    }

    private void confirm(String title, Consumer<GroupActions> action, Runnable done) {
        new MaterialAlertDialogBuilder(requireContext()).setTitle(title)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> mutate(action, done)).show();
    }

    private void mutate(Consumer<GroupActions> action, Runnable done) {
        if (busy) return;
        busy = true;
        run(store -> { action.accept(store); return null; }, unused -> {
            busy = false;
            done.run();
        }, () -> { busy = false; reload(); });
    }

    @Override public void onDestroyView() {
        binding = null;
        busy = false;
        super.onDestroyView();
    }
}
