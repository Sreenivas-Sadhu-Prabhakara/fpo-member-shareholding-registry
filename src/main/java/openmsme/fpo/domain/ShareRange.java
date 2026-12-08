package openmsme.fpo.domain;

import java.util.ArrayList;
import java.util.List;

/** A block of shares with consecutive distinctive numbers, both ends included. */
public record ShareRange(long from, long to) {

    public ShareRange {
        if (from < 1 || to < from) {
            throw new IllegalArgumentException("bad distinctive numbers " + from + "-" + to);
        }
    }

    public long count() {
        return to - from + 1;
    }

    @Override
    public String toString() {
        return from == to ? Long.toString(from) : from + "-" + to;
    }

    public static String join(List<ShareRange> ranges) {
        List<String> s = new ArrayList<>();
        for (ShareRange r : ranges) {
            s.add(r.toString());
        }
        return String.join(", ", s);
    }

    public static long total(List<ShareRange> ranges) {
        long n = 0;
        for (ShareRange r : ranges) {
            n += r.count();
        }
        return n;
    }

    /** Parses "1-10, 15" back into ranges. */
    public static List<ShareRange> parse(String s) {
        List<ShareRange> out = new ArrayList<>();
        for (String part : Text.clean(s).split(",")) {
            String p = part.trim();
            if (p.isEmpty()) {
                continue;
            }
            try {
                int dash = p.indexOf('-');
                out.add(dash < 0 ? new ShareRange(Long.parseLong(p), Long.parseLong(p))
                        : new ShareRange(Long.parseLong(p.substring(0, dash).trim()), Long.parseLong(p.substring(dash + 1).trim())));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("bad distinctive numbers '" + p + "'");
            }
        }
        return out;
    }
}
