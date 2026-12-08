package vn.edu.lwd7071.androidfinalproject.ui.chat;

import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import androidx.appcompat.widget.SwitchCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import java.util.ArrayList;
import vn.edu.lwd7071.androidfinalproject.R;
import vn.edu.lwd7071.androidfinalproject.core.ApiResult;
import vn.edu.lwd7071.androidfinalproject.data.repository.ChatRepository;

final class ChatSearchDialog {
    static void show(ChatFragment fragment, String room) {
        var context = fragment.requireContext();
        var box = new LinearLayout(context);
        int padding = context.getResources().getDimensionPixelSize(R.dimen.spacing_12);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(padding, 0, padding, 0);
        var query = new TextInputEditText(context);
        query.setSingleLine();
        query.setHint(R.string.chat_search);
        query.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(80) });
        var cached = new SwitchCompat(context);
        cached.setText(R.string.chat_search_cached);
        var status = new TextView(context);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var list = new ListView(context);
        int height = Math.min(240, fragment.getResources().getConfiguration().screenHeightDp / 3);
        var search = new MaterialButton(context);
        search.setText(R.string.chat_search);
        box.addView(query);
        box.addView(cached);
        box.addView(status);
        box.addView(list, new LinearLayout.LayoutParams(-1, Math.round(height * context.getResources().getDisplayMetrics().density)));
        box.addView(search);
        var rows = new ArrayList<ChatRepository.SearchHit>();
        var adapter = new ArrayAdapter<CharSequence>(context, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        var dialog = new MaterialAlertDialogBuilder(context).setTitle(R.string.chat_search).setView(box)
                .setNegativeButton(android.R.string.cancel, null).create();
        var state = new Object() {
            String value;
            String cursor;
            boolean local;
            int scanned;
        };
        search.setOnClickListener(v -> {
            String value = String.valueOf(query.getText()).trim();
            if (value.isEmpty()) return;
            if (!value.equals(state.value) || state.local != cached.isChecked() || state.cursor == null) {
                rows.clear();
                adapter.clear();
                state.value = value;
                state.local = cached.isChecked();
                state.cursor = null;
                state.scanned = 0;
            }
            search.setEnabled(false);
            fragment.model().repository().searchMessages(room, state.value, state.cursor, state.local, result -> {
                if (!dialog.isShowing()) return;
                search.setEnabled(true);
                if (result instanceof ApiResult.Success<ChatRepository.SearchPage> success) {
                    var page = success.value();
                    state.cursor = page.after();
                    state.scanned += page.scanned();
                    for (var row : page.matches()) {
                        rows.add(row);
                        var highlighted = new SpannableString(row.text());
                        highlighted.setSpan(new StyleSpan(Typeface.BOLD), row.start(), row.end(), 0);
                        adapter.add(highlighted);
                    }
                    status.setText(state.cursor == null ? context.getString(R.string.chat_search_total, rows.size())
                            : context.getString(R.string.chat_search_progress, rows.size(), state.scanned));
                    search.setText(state.cursor == null ? R.string.chat_search : R.string.chat_search_more);
                } else status.setText(R.string.chat_search_failed);
            });
        });
        list.setOnItemClickListener((parent, row, position, id) -> {
            dialog.dismiss();
            fragment.model().jumpTo(rows.get(position).id());
        });
        dialog.show();
    }
}
