package com.example.a20210207_checkmate2;

import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiny stopwatch helper used to measure app startup and Nightscout refresh performance.
 *
 * <p>Every line is written to logcat with the tag {@code SpeedCheck}, e.g.:
 *
 * <pre>
 *   adb logcat -s SpeedCheck
 *   I/SpeedCheck: [STARTUP  @  812 ms] +   96 ms (total   96 ms)  setContentView(activity_main) inflated
 * </pre>
 *
 * <p>Set {@link #ENABLED} to {@code false} to strip all timing output again.
 */
public final class SpeedLog {

    /** logcat tag: {@code adb logcat -s SpeedCheck} */
    public static final String TAG = "SpeedCheck";

    /** Master switch - flip to false to disable all timing output. */
    public static final boolean ENABLED = true;

    // Concurrent: startup work now runs on a background thread while the UI thread
    // keeps logging REFRESH/CHART laps.
    private static final Map<String, Long> sScopeStart = new ConcurrentHashMap<>();
    private static final Map<String, Long> sLastLap = new ConcurrentHashMap<>();

    /** Used only below API 24, where Process.getStartElapsedRealtime() is not available. */
    private static final long FALLBACK_PROCESS_START = SystemClock.elapsedRealtime();

    private SpeedLog() {
    }

    /** Milliseconds since the process was forked (best effort, exact on API 24+). */
    public static long sinceProcessStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime();
        }
        return SystemClock.elapsedRealtime() - FALLBACK_PROCESS_START;
    }

    /** Starts (or restarts) a named stopwatch scope. */
    public static void begin(String scope) {
        if (!ENABLED) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        sScopeStart.put(scope, now);
        sLastLap.put(scope, now);
        Log.i(TAG, prefix(scope) + "BEGIN");
    }

    /** Logs an informational mark. Does not touch the stopwatch. */
    public static void note(String scope, String label) {
        if (!ENABLED) {
            return;
        }
        Log.i(TAG, prefix(scope) + label);
    }

    /**
     * Logs the time elapsed since the previous lap (or since {@link #begin(String)})
     * and returns it in milliseconds.
     */
    public static long lap(String scope, String label) {
        if (!ENABLED) {
            return 0L;
        }
        long now = SystemClock.elapsedRealtime();
        Long start = sScopeStart.get(scope);
        Long last = sLastLap.get(scope);
        long delta = (last == null) ? 0L : now - last;
        long total = (start == null) ? 0L : now - start;
        sLastLap.put(scope, now);
        Log.i(TAG, String.format(Locale.US, "%s+%5d ms (total %5d ms)  %s",
                prefix(scope), delta, total, label));
        return delta;
    }

    private static String prefix(String scope) {
        return String.format(Locale.US, "[%-8s @%5d ms] ", scope, sinceProcessStart());
    }
}
