package vn.edu.lwd7071.androidfinalproject.ui.call;

import java.util.Map;
import org.webrtc.RTCStats;
import org.webrtc.RTCStatsReport;

final class CallVideoQuality {
    enum Level {
        AUDIO_ONLY(0, 0, 0),
        LOW(320, 240, 15),
        MEDIUM(480, 360, 20),
        HIGH(640, 480, 24);

        final int width;
        final int height;
        final int fps;

        Level(int width, int height, int fps) {
            this.width = width;
            this.height = height;
            this.fps = fps;
        }
    }

    private Level current = Level.HIGH;
    private Level pending = Level.HIGH;
    private int samples;

    Level update(RTCStatsReport report) {
        Map<String, RTCStats> stats = report.getStatsMap();
        RTCStats pair = null;
        double loss = -1;
        for (RTCStats stat : stats.values()) {
            var fields = stat.getMembers();
            if ("transport".equals(stat.getType()) && fields.get("selectedCandidatePairId") instanceof String id) {
                RTCStats selected = stats.get(id);
                if (selected != null) pair = selected;
            } else if (pair == null && "candidate-pair".equals(stat.getType())
                    && Boolean.TRUE.equals(fields.get("nominated")) && "succeeded".equals(fields.get("state"))) {
                pair = stat;
            } else if ("remote-inbound-rtp".equals(stat.getType()) && "video".equals(fields.get("kind"))) {
                loss = Math.max(loss, number(fields, "fractionLost"));
            }
        }
        if (pair == null) return current;
        return update(number(pair.getMembers(), "availableOutgoingBitrate"),
                number(pair.getMembers(), "currentRoundTripTime"), loss);
    }

    Level update(double bitrate, double latency, double loss) {
        Level target;
        if (current == Level.AUDIO_ONLY && latency >= 0 && latency < .35 && loss < .05) {
            // With video paused the bitrate estimate can be stale. Resume at low resolution first.
            target = Level.LOW;
        } else if ((bitrate > 0 && bitrate < 100_000) || loss >= .25 || latency >= 1.25) target = Level.AUDIO_ONLY;
        else if ((bitrate > 0 && bitrate < 300_000) || loss >= .12 || latency >= .65) target = Level.LOW;
        else if ((bitrate > 0 && bitrate < 700_000) || loss >= .05 || latency >= .35) target = Level.MEDIUM;
        else if (bitrate <= 0) target = current;
        else target = Level.HIGH;

        if (target == current) {
            samples = 0;
        } else {
            if (target != pending) samples = 0;
            pending = target;
            if (++samples >= (target.ordinal() < current.ordinal() ? 2 : 5)) {
                current = target;
                samples = 0;
            }
        }
        return current;
    }

    private static double number(Map<String, Object> fields, String key) {
        return fields.get(key) instanceof Number value ? value.doubleValue() : -1;
    }
}
