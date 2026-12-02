package ru.cloudseller.util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class TimeUtil {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT);

    private TimeUtil() {
    }

    public static String formatDateTime(long epochMillis, ZoneId zone) {
        String suffix = "Europe/Moscow".equals(zone.getId()) ? " МСК" : " (" + zone.getId() + ")";
        return DATE_TIME.format(ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), zone)) + suffix;
    }

    public static String formatCountdown(long millis) {
        long seconds = Math.max(0L, millis / 1000L);
        long hours = seconds / 3600L;
        long minutes = (seconds % 3600L) / 60L;
        long secs = seconds % 60L;
        if (hours > 0) {
            return String.format(Locale.ROOT, "%dч %02dм", hours, minutes);
        }
        if (minutes > 0) {
            return String.format(Locale.ROOT, "%dм %02dс", minutes, secs);
        }
        return String.format(Locale.ROOT, "%dс", secs);
    }

    /**
     * Returns the start of the current rotation window. The grid is anchored at
     * {@code resetHour} in the supplied timezone and repeats every
     * {@code intervalHours} hours.
     */
    public static long currentWindowStart(ZoneId zone, int resetHour, int intervalHours) {
        int interval = Math.max(1, intervalHours);
        ZonedDateTime now = ZonedDateTime.now(zone);
        ZonedDateTime anchor = now.toLocalDate().atTime(resetHour, 0).atZone(zone);

        while (anchor.isAfter(now)) {
            anchor = anchor.minusHours(interval);
        }
        while (!anchor.plusHours(interval).isAfter(now)) {
            anchor = anchor.plusHours(interval);
        }
        return anchor.toInstant().toEpochMilli();
    }
}
