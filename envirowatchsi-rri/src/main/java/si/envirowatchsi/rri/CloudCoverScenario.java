package si.envirowatchsi.rri;

import java.util.concurrent.TimeUnit;

record CloudCoverScenario(int initial, int target, int durationSeconds, long startedAt) {
    int percentageAt(long now) {
        double progress = Math.max(0, Math.min(1, (now - startedAt) / (double) durationNanos()));
        return (int) Math.round(initial + (target - initial) * progress);
    }

    boolean finishedAt(long now) {
        return now - startedAt >= durationNanos();
    }

    private long durationNanos() {
        return TimeUnit.SECONDS.toNanos(durationSeconds);
    }

    static String cloudClass(int percentage) {
        if (percentage <= 10) return "Jasno";
        if (percentage <= 40) return "Malo oblačno";
        if (percentage <= 70) return "Delno oblačno";
        if (percentage < 90) return "Pretežno oblačno";
        return "Oblačno";
    }
}
