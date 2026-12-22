package openmsme.fpo.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * The producer company's whole book: particulars, members, the share ledger,
 * the board and meetings. Every change goes through here so the rules are
 * checked in one place. No I/O.
 */
public final class Registry {

    private final Company company = new Company();
    private final List<Member> members = new ArrayList<>();
    private final List<ShareEvent> events = new ArrayList<>();
    private final List<Director> directors = new ArrayList<>();
    private final List<Meeting> meetings = new ArrayList<>();
    private int nextFolio = 1;
    private int nextDirector = 1;
    private int nextMeeting = 1;

    public Company company() { return company; }
    public List<Member> members() { return List.copyOf(members); }
    public List<ShareEvent> events() { return List.copyOf(events); }
    public List<Director> directors() { return List.copyOf(directors); }
    public List<Meeting> meetings() { return List.copyOf(meetings); }
    public int nextFolio() { return nextFolio; }
    public int nextDirector() { return nextDirector; }
    public int nextMeeting() { return nextMeeting; }

    /** The ledger after every event so far. */
    public Ledger ledger() {
        return Ledger.replay(events, null);
    }

    // ---------- members ----------

    public Member member(String folio) {
        String f = Text.clean(folio).toUpperCase();
        for (Member m : members) {
            if (m.folio().equals(f)) {
                return m;
            }
        }
        throw new IllegalArgumentException("no member with folio " + folio);
    }

    /** Admits a member under the next folio number, M0001 onwards. */
    public Member admit() {
        return new Member(String.format("M%04d", nextFolio));
    }

    /** Adds a member built by {@link #admit()} once its particulars are set. */
    public Member add(Member m) {
        if (m.name() == null) {
            throw new IllegalArgumentException("set the member's particulars first");
        }
        if (!m.folio().equals(String.format("M%04d", nextFolio))) {
            throw new IllegalStateException("folio " + m.folio() + " is not the next folio");
        }
        checkMember(m);
        members.add(m);
        nextFolio++;
        return m;
    }

    /** After editing a member: admission must not be later than their first ledger entry. */
    public void checkMember(Member m) {
        if (company.incorporated() != null && m.admitted().isBefore(company.incorporated())) {
            throw new IllegalArgumentException("admission cannot be before the company was incorporated");
        }
        for (ShareEvent e : events) {
            if ((e.toFolio().equals(m.folio()) || e.fromFolio().equals(m.folio())) && e.date().isBefore(m.admitted())) {
                throw new IllegalArgumentException("ledger entry " + e.number() + " for " + m.folio() + " is dated "
                        + e.date() + ", before that admission date");
            }
        }
    }

    /**
     * Records that a member has left. Their shares must have been transferred to an
     * active member first, so the register never shows shares held by a former member.
     */
    public void cease(String folio, LocalDate on, String reason) {
        Member m = member(folio);
        if (m.isCeased()) {
            throw new IllegalStateException(m.folio() + " already ceased on " + m.ceased());
        }
        long held = ledger().shares(m.folio());
        if (held > 0) {
            throw new IllegalStateException(m.folio() + " still holds " + held
                    + " shares: transfer them to an active member before recording cessation");
        }
        for (ShareEvent e : events) {
            if (e.date().isAfter(on) && (e.toFolio().equals(m.folio()) || e.fromFolio().equals(m.folio()))) {
                throw new IllegalStateException("the share ledger has entry " + e.number() + " for " + m.folio()
                        + " after " + on);
            }
        }
        for (Director d : directors) {
            if (d.folio().equals(m.folio()) && d.inOffice(on)) {
                throw new IllegalStateException(m.name() + " is a director: record their leaving the board first");
            }
        }
        m.cease(on, reason);
    }

    // ---------- shares ----------

    private LocalDate lastEventDate() {
        return events.isEmpty() ? null : events.get(events.size() - 1).date();
    }

    private void checkChronological(LocalDate on) {
        if (on == null) {
            throw new IllegalArgumentException("date is required");
        }
        LocalDate last = lastEventDate();
        if (last != null && on.isBefore(last)) {
            throw new IllegalArgumentException("the share ledger is in date order: the last entry is dated " + last);
        }
    }

    private Member activeMember(String folio, LocalDate on, String role) {
        Member m = member(folio);
        if (!m.activeOn(on)) {
            throw new IllegalStateException(role + " " + m.folio() + " (" + m.name() + ") is not an active member on " + on);
        }
        return m;
    }

    /** The next unused distinctive number. */
    public long nextDistinctive() {
        long next = 1;
        for (ShareEvent e : events) {
            for (ShareRange r : e.ranges()) {
                next = Math.max(next, r.to() + 1);
            }
        }
        return next;
    }

    /** Allots new, fully paid shares at face value to an active member. */
    public ShareEvent allot(String folio, LocalDate on, long shares, String authority, String note) {
        checkChronological(on);
        Member m = activeMember(folio, on, "allottee");
        if (shares < 1) {
            throw new IllegalArgumentException("allot at least one share");
        }
        long start = nextDistinctive();
        long amount = Math.multiplyExact(shares, company.faceValuePaise());
        ShareEvent e = new ShareEvent(events.size() + 1, ShareEvent.Kind.ALLOTMENT, on, "", m.folio(), shares,
                List.of(new ShareRange(start, start + shares - 1)), amount, Text.clean(authority), Text.clean(note));
        events.add(e);
        return e;
    }

    /**
     * Transfers shares between members. Shares of a producer company pass only to
     * an active member, with the board's approval, so both are required here.
     * With no distinctive numbers given, the transferor's lowest-numbered shares move.
     */
    public ShareEvent transfer(String fromFolio, String toFolio, LocalDate on, long shares, String numbers,
            long considerationPaise, String boardApproval, String note) {
        checkChronological(on);
        Member from = activeMember(fromFolio, on, "transferor");
        Member to = activeMember(toFolio, on, "transferee");
        if (from.folio().equals(to.folio())) {
            throw new IllegalArgumentException("transferor and transferee are the same member");
        }
        if (Text.clean(boardApproval).isEmpty()) {
            throw new IllegalArgumentException("a transfer needs the board's approval: enter the board resolution reference");
        }
        if (considerationPaise < 0) {
            throw new IllegalArgumentException("consideration cannot be negative");
        }
        Ledger now = ledger();
        List<ShareRange> ranges;
        if (Text.clean(numbers).isEmpty()) {
            if (shares < 1) {
                throw new IllegalArgumentException("transfer at least one share");
            }
            ranges = now.lowest(from.folio(), shares);
        } else {
            ranges = ShareRange.parse(numbers);
            now.checkHeld(from.folio(), ranges);
            long n = ShareRange.total(ranges);
            if (shares > 0 && shares != n) {
                throw new IllegalArgumentException("the distinctive numbers cover " + n + " shares, not " + shares);
            }
            shares = n;
            ranges = disjoint(ranges);
        }
        ShareEvent e = new ShareEvent(events.size() + 1, ShareEvent.Kind.TRANSFER, on, from.folio(), to.folio(), shares,
                ranges, considerationPaise, Text.clean(boardApproval), Text.clean(note));
        events.add(e);
        return e;
    }

    private static List<ShareRange> disjoint(List<ShareRange> ranges) {
        List<ShareRange> sorted = new ArrayList<>(ranges);
        sorted.sort((a, b) -> Long.compare(a.from(), b.from()));
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i).from() <= sorted.get(i - 1).to()) {
                throw new IllegalArgumentException("distinctive numbers overlap: " + sorted.get(i - 1) + " and " + sorted.get(i));
            }
        }
        return sorted;
    }

    /** Removes the most recent ledger entry, to correct a mistake. Earlier entries are never edited. */
    public ShareEvent undoLastEvent() {
        if (events.isEmpty()) {
            throw new IllegalStateException("the share ledger is empty");
        }
        ShareEvent last = events.get(events.size() - 1);
        for (Member m : members) {
            if (m.isCeased() && (last.toFolio().equals(m.folio()) || last.fromFolio().equals(m.folio()))) {
                throw new IllegalStateException("entry " + last.number() + " involves " + m.folio()
                        + ", who has since ceased; it can no longer be undone");
            }
        }
        events.remove(events.size() - 1);
        return last;
    }

    // ---------- directors ----------

    public Director director(int id) {
        for (Director d : directors) {
            if (d.id() == id) {
                return d;
            }
        }
        throw new IllegalArgumentException("no director " + id);
    }

    public Director newDirector() {
        return new Director(nextDirector);
    }

    public Director add(Director d) {
        if (d.name() == null || d.id() != nextDirector) {
            throw new IllegalStateException("set the director's particulars first");
        }
        checkDirector(d);
        directors.add(d);
        nextDirector++;
        return d;
    }

    /** An elected director must be an active member on the date of appointment. Also call after editing. */
    public void checkDirector(Director d) {
        if (!d.folio().isEmpty()) {
            Member m = member(d.folio());
            if (!m.activeOn(d.appointed())) {
                throw new IllegalStateException(m.folio() + " (" + m.name() + ") is not an active member on " + d.appointed());
            }
        }
        if (!d.din().isEmpty()) {
            for (Director o : directors) {
                if (o != d && o.din().equals(d.din()) && o.ceased() == null) {
                    throw new IllegalStateException("DIN " + d.din() + " is already on the board as " + o.name());
                }
            }
        }
    }

    // ---------- meetings ----------

    public Meeting meeting(int id) {
        for (Meeting m : meetings) {
            if (m.id() == id) {
                return m;
            }
        }
        throw new IllegalArgumentException("no meeting " + id);
    }

    public Meeting addMeeting(Meeting.Type type, LocalDate date, String venue, String notes) {
        Meeting m = new Meeting(nextMeeting);
        m.particulars(type, date, venue, notes);
        meetings.add(m);
        nextMeeting++;
        return m;
    }

    public void deleteMeeting(int id) {
        meetings.remove(meeting(id));
    }

    /** Members entitled to attend and vote at a general meeting on that day: active and holding a share. */
    public List<Member> eligibleVoters(LocalDate day) {
        Ledger l = Ledger.replay(events, day);
        List<Member> out = new ArrayList<>();
        for (Member m : members) {
            if (m.activeOn(day) && l.shares(m.folio()) > 0) {
                out.add(m);
            }
        }
        return out;
    }

    public List<Director> directorsInOffice(LocalDate day) {
        List<Director> out = new ArrayList<>();
        for (Director d : directors) {
            if (d.inOffice(day)) {
                out.add(d);
            }
        }
        return out;
    }

    /** Who may be marked present: member folios for a general meeting, director ids for a board meeting. */
    public List<String> entitled(Meeting m) {
        List<String> out = new ArrayList<>();
        if (m.type().general()) {
            for (Member x : eligibleVoters(m.date())) {
                out.add(x.folio());
            }
        } else {
            for (Director d : directorsInOffice(m.date())) {
                out.add(Integer.toString(d.id()));
            }
        }
        return out;
    }

    public void setAttendance(int meetingId, List<String> who) {
        Meeting m = meeting(meetingId);
        List<String> allowed = entitled(m);
        List<String> clean = new ArrayList<>();
        for (String w : who) {
            String k = Text.clean(w).toUpperCase();
            if (k.isEmpty() || clean.contains(k)) {
                continue;
            }
            if (!allowed.contains(k)) {
                throw new IllegalArgumentException(k + (m.type().general()
                        ? " is not a member holding shares on " + m.date()
                        : " is not a director in office on " + m.date()));
            }
            clean.add(k);
        }
        m.attendance(clean);
    }

    public Meeting.Resolution addResolution(int meetingId, String text, Meeting.Resolution.Kind kind) {
        return meeting(meetingId).addResolution(text, kind);
    }

    public void removeLastResolution(int meetingId) {
        meeting(meetingId).removeLastResolution();
    }

    public void vote(int meetingId, int resolution, String voter, Meeting.Vote v) {
        meeting(meetingId).vote(resolution, Text.clean(voter).toUpperCase(), v);
    }

    /** Records the same vote for everyone present who has not voted yet (a unanimous show of hands). */
    public void voteRest(int meetingId, int resolution, Meeting.Vote v) {
        Meeting m = meeting(meetingId);
        Meeting.Resolution r = m.resolution(resolution);
        for (String p : m.presentInOrder()) {
            if (r.voteOf(p) == null) {
                m.vote(resolution, p, v);
            }
        }
    }

    /** Everyone who is a member on that day, with or without shares: the total membership the quorum counts. */
    public int membership(LocalDate day) {
        int n = 0;
        for (Member m : members) {
            if (m.activeOn(day)) {
                n++;
            }
        }
        return n;
    }

    /** Quorum needed for a meeting on its date, by {@link ProducerRules}. */
    public int quorum(Meeting m) {
        return m.type().general()
                ? ProducerRules.generalQuorum(membership(m.date()), company.generalQuorum())
                : ProducerRules.boardQuorum(directorsInOffice(m.date()).size());
    }

    /** How that number was reached, with the section. */
    public String quorumBasis(Meeting m) {
        if (!m.type().general()) {
            return "one-third of " + directorsInOffice(m.date()).size() + " directors, at least three, section 378V(4)";
        }
        int n = membership(m.date());
        return company.generalQuorum() > ProducerRules.oneFourth(n)
                ? "set by your articles, above one-fourth of " + n + " members"
                : "one-fourth of " + n + " members, section 378Y";
    }

    // ---------- loading ----------

    /** Rebuilds a registry from saved parts; the share ledger is replayed so a damaged file is refused. */
    public void restore(List<Member> ms, List<ShareEvent> es, List<Director> ds, List<Meeting> mts, int nextFolio,
            int nextDirector, int nextMeeting) {
        members.clear();
        members.addAll(ms);
        events.clear();
        events.addAll(es);
        directors.clear();
        directors.addAll(ds);
        meetings.clear();
        meetings.addAll(mts);
        this.nextFolio = nextFolio;
        this.nextDirector = nextDirector;
        this.nextMeeting = nextMeeting;
        try {
            ledger();
        } catch (IllegalStateException e) {
            throw new IllegalArgumentException("share ledger does not replay: " + e.getMessage(), e);
        }
    }

    public static void restoreLeaving(Director d, LocalDate on, String reason) {
        d.restoreLeaving(on, reason);
    }

    public static void restoreMemberCessation(Member m, LocalDate on, String reason) {
        m.restoreCessation(on, reason);
    }

    public static void restoreVote(Meeting m, Meeting.Resolution r, String voter, Meeting.Vote v) {
        m.restoreVote(r, voter, v);
    }

    public static void restoreResolution(Meeting m, Meeting.Resolution r) {
        m.restoreResolution(r);
    }

    public static void restoreAttendance(Meeting m, List<String> who) {
        m.attendance(who);
    }
}
