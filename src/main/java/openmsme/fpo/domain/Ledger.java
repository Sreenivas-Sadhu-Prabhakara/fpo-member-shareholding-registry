package openmsme.fpo.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Who holds which distinctive numbers, found by replaying the share ledger up
 * to a date. Pure: the same events always give the same holdings.
 */
public final class Ledger {

    private final Map<String, TreeMap<Long, ShareRange>> held = new LinkedHashMap<>();
    private long issued;
    private long paidUpPaise;

    private Ledger() {
    }

    /** Replays every event dated on or before {@code day} (null = all events). */
    public static Ledger replay(List<ShareEvent> events, LocalDate day) {
        Ledger l = new Ledger();
        for (ShareEvent e : events) {
            if (day != null && e.date().isAfter(day)) {
                break;
            }
            l.apply(e);
        }
        return l;
    }

    void apply(ShareEvent e) {
        if (e.kind() == ShareEvent.Kind.ALLOTMENT) {
            TreeMap<Long, ShareRange> to = held.computeIfAbsent(e.toFolio(), k -> new TreeMap<>());
            for (ShareRange r : e.ranges()) {
                to.put(r.from(), r);
            }
            merge(to);
            issued += e.shares();
            paidUpPaise += e.amountPaise();
            return;
        }
        TreeMap<Long, ShareRange> from = held.get(e.fromFolio());
        for (ShareRange r : e.ranges()) {
            remove(from, r, e);
        }
        TreeMap<Long, ShareRange> to = held.computeIfAbsent(e.toFolio(), k -> new TreeMap<>());
        for (ShareRange r : e.ranges()) {
            to.put(r.from(), r);
        }
        merge(to);
    }

    private static void remove(TreeMap<Long, ShareRange> from, ShareRange r, ShareEvent e) {
        Map.Entry<Long, ShareRange> hit = from == null ? null : from.floorEntry(r.from());
        if (hit == null || hit.getValue().to() < r.to()) {
            throw new IllegalStateException("transfer " + e.number() + ": shares " + r + " are not held by " + e.fromFolio());
        }
        ShareRange h = hit.getValue();
        from.remove(h.from());
        if (h.from() < r.from()) {
            from.put(h.from(), new ShareRange(h.from(), r.from() - 1));
        }
        if (r.to() < h.to()) {
            from.put(r.to() + 1, new ShareRange(r.to() + 1, h.to()));
        }
    }

    private static void merge(TreeMap<Long, ShareRange> m) {
        List<ShareRange> all = new ArrayList<>(m.values());
        m.clear();
        ShareRange cur = null;
        for (ShareRange r : all) {
            if (cur != null && cur.to() + 1 == r.from()) {
                cur = new ShareRange(cur.from(), r.to());
            } else {
                if (cur != null) {
                    m.put(cur.from(), cur);
                }
                cur = r;
            }
        }
        if (cur != null) {
            m.put(cur.from(), cur);
        }
    }

    public long shares(String folio) {
        TreeMap<Long, ShareRange> m = held.get(folio);
        return m == null ? 0 : ShareRange.total(new ArrayList<>(m.values()));
    }

    public List<ShareRange> ranges(String folio) {
        TreeMap<Long, ShareRange> m = held.get(folio);
        return m == null ? List.of() : List.copyOf(m.values());
    }

    /**
     * The lowest-numbered {@code n} shares a folio holds: the block a transfer
     * moves unless the transfer names its own numbers.
     */
    public List<ShareRange> lowest(String folio, long n) {
        List<ShareRange> out = new ArrayList<>();
        long left = n;
        for (ShareRange r : ranges(folio)) {
            if (left == 0) {
                break;
            }
            long take = Math.min(left, r.count());
            out.add(new ShareRange(r.from(), r.from() + take - 1));
            left -= take;
        }
        if (left > 0) {
            throw new IllegalStateException(folio + " holds " + shares(folio) + " shares, fewer than " + n);
        }
        return out;
    }

    /** Checks that every named range is held by the folio. */
    public void checkHeld(String folio, List<ShareRange> ranges) {
        TreeMap<Long, ShareRange> m = held.get(folio);
        for (ShareRange r : ranges) {
            Map.Entry<Long, ShareRange> hit = m == null ? null : m.floorEntry(r.from());
            if (hit == null || hit.getValue().to() < r.to()) {
                throw new IllegalStateException("shares " + r + " are not held by " + folio);
            }
        }
    }

    public long issued() {
        return issued;
    }

    public long paidUpPaise() {
        return paidUpPaise;
    }
}
