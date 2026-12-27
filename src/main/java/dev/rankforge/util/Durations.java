package dev.rankforge.util;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads and writes lengths of time such as 30d or 1w12h. */
public final class Durations {
    public static final String HELP = "Use a time like 30m, 12h, 7d, 2w, 1mo or 1y, or type permanent.";
    private static final Duration MAX = Duration.ofDays(3650);
    private static final Pattern PART = Pattern.compile("(\\d{1,6})(mo|[smhdwy])");

    private Durations() {}

    /** Returns zero for a permanent rank, or null if the text isn't a length of time. */
    public static Duration parse(String input) {
        String text = input.toLowerCase(Locale.ROOT).replace(" ", "");
        if (text.isEmpty() || text.equals("permanent") || text.equals("perm") || text.equals("forever")) {
            return Duration.ZERO;
        }
        Matcher part = PART.matcher(text);
        Duration total = Duration.ZERO;
        int end = 0;
        while (part.find() && part.start() == end) {
            long amount = Long.parseLong(part.group(1));
            total = total.plus(switch (part.group(2)) {
                case "s" -> Duration.ofSeconds(amount);
                case "m" -> Duration.ofMinutes(amount);
                case "h" -> Duration.ofHours(amount);
                case "d" -> Duration.ofDays(amount);
                case "w" -> Duration.ofDays(amount * 7);
                case "mo" -> Duration.ofDays(amount * 30);
                default -> Duration.ofDays(amount * 365);
            });
            end = part.end();
        }
        return end != text.length() || total.isZero() || total.compareTo(MAX) > 0 ? null : total;
    }

    /** The two largest units, for example "6 days 23 hours". */
    public static String format(Duration length) {
        List<String> parts = new ArrayList<>();
        add(parts, length.toDays(), "day");
        add(parts, length.toHoursPart(), "hour");
        add(parts, length.toMinutesPart(), "minute");
        add(parts, length.toSecondsPart(), "second");
        return parts.isEmpty() ? "less than a second" : String.join(" ", parts.subList(0, Math.min(2, parts.size())));
    }

    private static void add(List<String> parts, long amount, String unit) {
        if (amount > 0) {
            parts.add(amount + " " + unit + (amount == 1 ? "" : "s"));
        }
    }
}
