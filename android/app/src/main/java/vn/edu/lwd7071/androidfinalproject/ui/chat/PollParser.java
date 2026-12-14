package vn.edu.lwd7071.androidfinalproject.ui.chat;

import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Pure JSON helper for group polls: parsing, vote tallies, percentages, and serialization. */
public final class PollParser {
    public record Option(int index, String label, int votes, int percent) {}
    public record Poll(String question, List<Option> options, int totalVotes, @Nullable Integer myVote) {}

    private PollParser() {}

    @Nullable public static Poll parse(@Nullable String rawJson, @Nullable String myUid) {
        if (rawJson == null || rawJson.trim().isEmpty()) return null;
        try {
            var root = new JSONObject(rawJson);
            String question = root.optString("question", "").trim();
            var rawOptions = root.optJSONArray("options");
            if (question.isEmpty() || rawOptions == null || rawOptions.length() < 2) return null;
            var optionLabels = new ArrayList<String>(rawOptions.length());
            for (int i = 0; i < rawOptions.length(); i++) optionLabels.add(rawOptions.optString(i, "").trim());
            var votesMap = new HashMap<String, Integer>();
            var votes = root.optJSONObject("votes");
            if (votes != null) {
                for (var keys = votes.keys(); keys.hasNext();) {
                    String uid = keys.next();
                    votesMap.put(uid, votes.optInt(uid, -1));
                }
            }
            return summarize(question, optionLabels, votesMap, myUid);
        } catch (JSONException invalid) {
            return null;
        }
    }

    @Nullable static Poll summarize(@Nullable String rawQuestion, @Nullable List<String> optionLabels,
            @Nullable Map<String, Integer> votesMap, @Nullable String myUid) {
        String question = rawQuestion == null ? "" : rawQuestion.trim();
        if (question.isEmpty() || optionLabels == null || optionLabels.size() < 2) return null;
        int count = optionLabels.size();
        int[] tallies = new int[count];
        int total = 0;
        Integer myVote = null;
        if (votesMap != null) {
            for (var entry : votesMap.entrySet()) {
                Integer idx = entry.getValue();
                if (idx != null && idx >= 0 && idx < count) {
                    tallies[idx]++;
                    total++;
                    if (entry.getKey().equals(myUid)) myVote = idx;
                }
            }
        }
        var options = new ArrayList<Option>(count);
        for (int i = 0; i < count; i++) {
            String label = optionLabels.get(i) == null ? "" : optionLabels.get(i).trim();
            int pct = total == 0 ? 0 : (int) Math.round(tallies[i] * 100.0 / total);
            options.add(new Option(i, label, tallies[i], pct));
        }
        return new Poll(question, Collections.unmodifiableList(options), total, myVote);
    }

    @Nullable static List<String> sanitizeOptions(@Nullable List<String> rawOptions) {
        if (rawOptions == null) return null;
        var unique = new LinkedHashSet<String>();
        for (String item : rawOptions) {
            String trimmed = item == null ? "" : item.trim();
            if (!trimmed.isEmpty() && trimmed.length() <= 80) unique.add(trimmed);
        }
        return unique.size() >= 2 && unique.size() <= 5 ? new ArrayList<>(unique) : null;
    }

    @Nullable public static String toJson(@Nullable String question, @Nullable List<String> rawOptions) {
        String q = question == null ? "" : question.trim();
        var options = sanitizeOptions(rawOptions);
        if (q.isEmpty() || q.length() > 200 || options == null) return null;
        try {
            var root = new JSONObject();
            root.put("question", q);
            var arr = new JSONArray();
            for (String opt : options) arr.put(opt);
            root.put("options", arr);
            root.put("votes", new JSONObject());
            return root.toString();
        } catch (JSONException unexpected) {
            return null;
        }
    }
}
