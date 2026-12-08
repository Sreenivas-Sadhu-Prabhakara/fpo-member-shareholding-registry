package openmsme.fpo.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A general meeting (AGM or EGM) of members, or a meeting of the board: who
 * attended, and how each person present voted on each resolution. For general
 * meetings attendees are member folios; for board meetings, director ids.
 */
public final class Meeting {

    public enum Type {
        AGM("Annual general meeting"), EGM("Extraordinary general meeting"), BOARD("Board meeting");

        private final String label;

        Type(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public boolean general() {
            return this != BOARD;
        }

        public static Type parse(String s) {
            try {
                return valueOf(Text.clean(s).toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("meeting type must be AGM, EGM or BOARD");
            }
        }
    }

    public enum Vote {
        FOR, AGAINST, ABSTAIN;

        public static Vote parse(String s) {
            try {
                return valueOf(Text.clean(s).toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("vote must be FOR, AGAINST or ABSTAIN");
            }
        }
    }

    public static final class Resolution {

        public enum Kind {
            ORDINARY, SPECIAL;

            public static Kind parse(String s) {
                String c = Text.clean(s).toUpperCase();
                return c.isEmpty() ? ORDINARY : valueOf(c);
            }
        }

        private final int number;
        private final String text;
        private final Kind kind;
        private final Map<String, Vote> votes = new LinkedHashMap<>();

        public Resolution(int number, String text, Kind kind) {
            this.number = number;
            this.text = Text.required("resolution text", text);
            this.kind = kind == null ? Kind.ORDINARY : kind;
        }

        public int number() { return number; }
        public String text() { return text; }
        public Kind kind() { return kind; }
        public Map<String, Vote> votes() { return Map.copyOf(votes); }

        public Vote voteOf(String voter) {
            return votes.get(voter);
        }

        void vote(String voter, Vote v) {
            if (v == null) {
                votes.remove(voter);
            } else {
                votes.put(voter, v);
            }
        }

        public int count(Vote v) {
            int n = 0;
            for (Vote x : votes.values()) {
                if (x == v) {
                    n++;
                }
            }
            return n;
        }

        /**
         * Ordinary: more votes for than against. Special: votes for at least three
         * times the votes against (Companies Act 2013, section 114). One vote per
         * person present: a producer company of individual members votes one
         * member one vote, whatever the shareholding.
         */
        public boolean passed() {
            int f = count(Vote.FOR);
            int a = count(Vote.AGAINST);
            if (f == 0) {
                return false;
            }
            return kind == Kind.SPECIAL ? f >= 3L * a : f > a;
        }
    }

    private final int id;
    private Type type;
    private LocalDate date;
    private String venue;
    private String notes;
    private final Set<String> present = new LinkedHashSet<>();
    private final List<Resolution> resolutions = new ArrayList<>();

    public Meeting(int id) {
        this.id = id;
    }

    public int id() { return id; }
    public Type type() { return type; }
    public LocalDate date() { return date; }
    public String venue() { return venue; }
    public String notes() { return notes; }
    public Set<String> present() { return Set.copyOf(present); }
    public List<String> presentInOrder() { return List.copyOf(present); }
    public List<Resolution> resolutions() { return List.copyOf(resolutions); }

    public void particulars(Type type, LocalDate date, String venue, String notes) {
        if (type == null || date == null) {
            throw new IllegalArgumentException("meeting type and date are required");
        }
        if (this.type != null && this.type.general() != type.general() && !present.isEmpty()) {
            throw new IllegalArgumentException("clear the attendance before switching between a general and a board meeting");
        }
        this.type = type;
        this.date = date;
        this.venue = Text.clean(venue);
        this.notes = Text.clean(notes);
    }

    void attendance(List<String> who) {
        present.clear();
        present.addAll(who);
        // A vote from someone no longer marked present is dropped with their attendance.
        for (Resolution r : resolutions) {
            for (String v : List.copyOf(r.votes.keySet())) {
                if (!present.contains(v)) {
                    r.votes.remove(v);
                }
            }
        }
    }

    Resolution addResolution(String text, Resolution.Kind kind) {
        if (kind == Resolution.Kind.SPECIAL && !type.general()) {
            throw new IllegalArgumentException("special resolutions are passed by members in a general meeting, not by the board");
        }
        Resolution r = new Resolution(resolutions.size() + 1, text, kind);
        resolutions.add(r);
        return r;
    }

    void restoreResolution(Resolution r) {
        resolutions.add(r);
    }

    void restoreVote(Resolution r, String voter, Vote v) {
        r.vote(voter, v);
    }

    public Resolution resolution(int n) {
        if (n < 1 || n > resolutions.size()) {
            throw new IllegalArgumentException("no resolution " + n + " in this meeting");
        }
        return resolutions.get(n - 1);
    }

    void removeLastResolution() {
        if (resolutions.isEmpty()) {
            throw new IllegalArgumentException("this meeting has no resolutions");
        }
        resolutions.remove(resolutions.size() - 1);
    }

    void vote(int n, String voter, Vote v) {
        if (v != null && !present.contains(voter)) {
            throw new IllegalArgumentException(voter + " is not marked present, so cannot vote");
        }
        resolution(n).vote(voter, v);
    }
}
