package com.rok.mobileagent.diagnostics;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Small local log buffer. Kept in existing private Android preferences. */
public final class EventJournal {
    public static final int MAX_ENTRIES = 16;
    private EventJournal() {}

    public static String append(String previous, long timestamp,
                                String screen, String reason) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.ROOT)
                .format(new Date(Math.max(0L, timestamp)));
        String entry = time + " | " + clean(screen, 60) + " | " + clean(reason, 125);
        String input = previous == null ? "" : previous.trim();
        String[] lines = input.isEmpty() ? new String[0] : input.split("\n");
        StringBuilder result = new StringBuilder(entry);
        for (int i = 0; i < Math.min(MAX_ENTRIES - 1, lines.length); i++)
            result.append("\n").append(lines[i]);
        return result.toString();
    }

    private static String clean(String value, int maxLength) {
        if (value == null) return "";
        String result = value.replace('\n',' ').replace('\r',' ').replace('|','/');
        return result.length() > maxLength ? result.substring(0,maxLength) : result;
    }
}
