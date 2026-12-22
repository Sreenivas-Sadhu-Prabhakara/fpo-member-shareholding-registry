package openmsme.fpo.app;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import openmsme.fpo.domain.Company;
import openmsme.fpo.domain.Director;
import openmsme.fpo.domain.FarmerClass;
import openmsme.fpo.domain.LandParcel;
import openmsme.fpo.domain.Ledger;
import openmsme.fpo.domain.Meeting;
import openmsme.fpo.domain.Member;
import openmsme.fpo.domain.Registry;
import openmsme.fpo.domain.ShareEvent;
import openmsme.fpo.domain.ShareRange;
import openmsme.fpo.domain.Text;

/** Converts the registry to and from the plain maps and lists {@link Json} reads and writes. */
final class Codec {

    static final int FORMAT = 1;

    private Codec() {
    }

    // ---------- the data file ----------

    static Map<String, Object> registry(Registry r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("format", FORMAT);
        m.put("company", company(r.company()));
        m.put("nextFolio", r.nextFolio());
        m.put("nextDirector", r.nextDirector());
        m.put("nextMeeting", r.nextMeeting());
        List<Object> ms = new ArrayList<>();
        for (Member x : r.members()) {
            ms.add(member(x));
        }
        m.put("members", ms);
        List<Object> es = new ArrayList<>();
        for (ShareEvent e : r.events()) {
            es.add(event(e));
        }
        m.put("ledger", es);
        List<Object> ds = new ArrayList<>();
        for (Director d : r.directors()) {
            ds.add(director(d));
        }
        m.put("directors", ds);
        List<Object> mts = new ArrayList<>();
        for (Meeting x : r.meetings()) {
            mts.add(meeting(x));
        }
        m.put("meetings", mts);
        return m;
    }

    static Registry registry(Map<String, Object> m) {
        int format = integer(m, "format", FORMAT);
        if (format != FORMAT) {
            throw new IllegalArgumentException("data file format " + format + " is not supported by this version");
        }
        Registry r = new Registry();
        applyCompany(r.company(), asMap(m.getOrDefault("company", Map.of())));
        List<Member> ms = new ArrayList<>();
        for (Object o : list(m, "members")) {
            Map<String, Object> mm = asMap(o);
            Member x = new Member(str(mm, "folio"));
            applyMember(x, mm);
            for (Object p : list(mm, "land")) {
                x.addLand(land(asMap(p)));
            }
            if (date(mm, "ceased") != null) {
                Registry.restoreMemberCessation(x, date(mm, "ceased"), str(mm, "ceasedReason"));
            }
            ms.add(x);
        }
        List<ShareEvent> es = new ArrayList<>();
        for (Object o : list(m, "ledger")) {
            Map<String, Object> em = asMap(o);
            try {
                es.add(new ShareEvent(integer(em, "number", 0), ShareEvent.Kind.valueOf(str(em, "kind")), date(em, "date"),
                        str(em, "from"), str(em, "to"), longValue(em, "shares"), ShareRange.parse(str(em, "numbers")),
                        longValue(em, "amountPaise"), str(em, "authority"), str(em, "note")));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("ledger entry: " + e.getMessage(), e);
            }
        }
        List<Director> ds = new ArrayList<>();
        for (Object o : list(m, "directors")) {
            Map<String, Object> dm = asMap(o);
            Director d = new Director(integer(dm, "id", 0));
            applyDirector(d, dm);
            if (date(dm, "ceased") != null) {
                Registry.restoreLeaving(d, date(dm, "ceased"), str(dm, "ceasedReason"));
            }
            ds.add(d);
        }
        List<Meeting> mts = new ArrayList<>();
        for (Object o : list(m, "meetings")) {
            Map<String, Object> mm = asMap(o);
            Meeting x = new Meeting(integer(mm, "id", 0));
            x.particulars(Meeting.Type.parse(str(mm, "type")), date(mm, "date"), str(mm, "venue"), str(mm, "notes"));
            List<String> present = new ArrayList<>();
            for (Object p : list(mm, "present")) {
                present.add(String.valueOf(p));
            }
            Registry.restoreAttendance(x, present);
            for (Object ro : list(mm, "resolutions")) {
                Map<String, Object> rm = asMap(ro);
                Meeting.Resolution res = new Meeting.Resolution(integer(rm, "number", 0), str(rm, "text"),
                        Meeting.Resolution.Kind.parse(str(rm, "kind")));
                Registry.restoreResolution(x, res);
                for (Map.Entry<String, Object> v : asMap(rm.getOrDefault("votes", Map.of())).entrySet()) {
                    Registry.restoreVote(x, res, v.getKey(), Meeting.Vote.parse(String.valueOf(v.getValue())));
                }
            }
            mts.add(x);
        }
        r.restore(ms, es, ds, mts, integer(m, "nextFolio", ms.size() + 1), integer(m, "nextDirector", ds.size() + 1),
                integer(m, "nextMeeting", mts.size() + 1));
        return r;
    }

    static Map<String, Object> company(Company c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", c.name());
        m.put("cin", c.cin());
        m.put("registeredOffice", c.registeredOffice());
        m.put("incorporated", c.incorporated() == null ? "" : c.incorporated().toString());
        m.put("yearEnd", String.format("%02d-%02d", c.yearEnd().getMonthValue(), c.yearEnd().getDayOfMonth()));
        m.put("faceValue", Text.rupees(c.faceValuePaise()).replace(",", ""));
        m.put("generalQuorum", c.generalQuorum());
        m.put("minDirectors", c.minDirectors());
        m.put("maxDirectors", c.maxDirectors());
        m.put("schemeMinMembers", c.schemeMinMembers());
        m.put("maxHoldingPercent", c.maxHoldingPercent().toPlainString());
        m.put("smallMarginalMinPercent", c.smallMarginalMinPercent().toPlainString());
        m.put("marginalBelowHa", c.marginalBelowHa().toPlainString());
        m.put("smallBelowHa", c.smallBelowHa().toPlainString());
        return m;
    }

    static void applyCompany(Company c, Map<String, Object> m) {
        MonthDay ye;
        try {
            String s = str(m, "yearEnd").trim();
            ye = s.isEmpty() ? MonthDay.of(3, 31) : MonthDay.parse("--" + s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("financial year end must be MM-DD, like 03-31");
        }
        String fv = str(m, "faceValue");
        c.set(str(m, "name"), str(m, "cin"), str(m, "registeredOffice"), date(m, "incorporated"), ye,
                fv.isBlank() ? c.faceValuePaise() : Text.paise(fv), integer(m, "generalQuorum", 0),
                integer(m, "minDirectors", 5), integer(m, "maxDirectors", 15), integer(m, "schemeMinMembers", 300),
                dec(m, "maxHoldingPercent", "10"), dec(m, "smallMarginalMinPercent", "50"), dec(m, "marginalBelowHa", "1"),
                dec(m, "smallBelowHa", "2"));
    }

    static Map<String, Object> member(Member x) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("folio", x.folio());
        m.put("name", x.name());
        m.put("guardian", x.guardian());
        m.put("gender", x.gender().name());
        m.put("category", x.category().name());
        m.put("address", x.address());
        m.put("village", x.village());
        m.put("phone", x.phone());
        m.put("produce", x.produce());
        m.put("idType", x.idType().name());
        m.put("idRef", x.idRef());
        m.put("pan", x.pan());
        m.put("nominee", x.nominee());
        m.put("admitted", x.admitted().toString());
        m.put("ceased", x.ceased() == null ? "" : x.ceased().toString());
        m.put("ceasedReason", x.ceasedReason());
        List<Object> land = new ArrayList<>();
        for (LandParcel p : x.land()) {
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("surveyNo", p.surveyNo());
            pm.put("village", p.village());
            pm.put("areaHa", p.areaHa().toPlainString());
            pm.put("tenure", p.tenure().name());
            land.add(pm);
        }
        m.put("land", land);
        return m;
    }

    static void applyMember(Member x, Map<String, Object> m) {
        try {
            x.particulars(str(m, "name"), str(m, "guardian"), Member.Gender.valueOf(orDefault(str(m, "gender"), "NA")),
                    Member.Category.parse(str(m, "category")), str(m, "address"), str(m, "village"), str(m, "phone"),
                    str(m, "produce"), Member.IdType.parse(str(m, "idType")), str(m, "idRef"), str(m, "pan"),
                    str(m, "nominee"), date(m, "admitted"));
        } catch (IllegalArgumentException e) {
            String f = x.folio();
            throw new IllegalArgumentException((f.isEmpty() ? "" : f + ": ") + e.getMessage(), e);
        }
    }

    static LandParcel land(Map<String, Object> m) {
        String area = str(m, "areaHa");
        return area.isBlank()
                ? LandParcel.of(str(m, "surveyNo"), str(m, "village"), str(m, "area"), str(m, "unit"), str(m, "tenure"))
                : LandParcel.of(str(m, "surveyNo"), str(m, "village"), area, "ha", str(m, "tenure"));
    }

    static Map<String, Object> event(ShareEvent e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("number", e.number());
        m.put("kind", e.kind().name());
        m.put("date", e.date().toString());
        m.put("from", e.fromFolio());
        m.put("to", e.toFolio());
        m.put("shares", e.shares());
        m.put("numbers", ShareRange.join(e.ranges()));
        m.put("amountPaise", e.amountPaise());
        m.put("authority", e.authority());
        m.put("note", e.note());
        return m;
    }

    static Map<String, Object> director(Director d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.id());
        m.put("din", d.din());
        m.put("name", d.name());
        m.put("folio", d.folio());
        m.put("kind", d.kind().name());
        m.put("designation", d.designation());
        m.put("appointed", d.appointed().toString());
        m.put("ceased", d.ceased() == null ? "" : d.ceased().toString());
        m.put("ceasedReason", d.ceasedReason());
        return m;
    }

    static void applyDirector(Director d, Map<String, Object> m) {
        d.particulars(str(m, "din"), str(m, "name"), str(m, "folio"), Director.Kind.parse(str(m, "kind")),
                str(m, "designation"), date(m, "appointed"));
    }

    static Map<String, Object> meeting(Meeting x) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", x.id());
        m.put("type", x.type().name());
        m.put("date", x.date().toString());
        m.put("venue", x.venue());
        m.put("notes", x.notes());
        m.put("present", new ArrayList<Object>(x.presentInOrder()));
        List<Object> rs = new ArrayList<>();
        for (Meeting.Resolution res : x.resolutions()) {
            Map<String, Object> rm = new LinkedHashMap<>();
            rm.put("number", res.number());
            rm.put("text", res.text());
            rm.put("kind", res.kind().name());
            Map<String, Object> votes = new LinkedHashMap<>();
            for (String p : x.presentInOrder()) {
                Meeting.Vote v = res.voteOf(p);
                if (v != null) {
                    votes.put(p, v.name());
                }
            }
            rm.put("votes", votes);
            rs.add(rm);
        }
        m.put("resolutions", rs);
        return m;
    }

    // ---------- views for the interface ----------

    /** Members with their current holding and land class, for the interface. */
    static List<Object> memberRows(Registry r, LocalDate today) {
        Ledger l = r.ledger();
        List<Object> out = new ArrayList<>();
        for (Member x : r.members()) {
            Map<String, Object> m = member(x);
            m.put("shares", l.shares(x.folio()));
            m.put("numbers", ShareRange.join(l.ranges(x.folio())));
            m.put("active", x.activeOn(today));
            m.put("operatedHa", x.operatedHa().toPlainString());
            m.put("class", FarmerClass.of(x, r.company()).label());
            out.add(m);
        }
        return out;
    }

    static Map<String, Object> meetingView(Registry r, Meeting x) {
        Map<String, Object> m = meeting(x);
        m.put("label", x.type().label());
        m.put("quorum", r.quorum(x));
        m.put("quorumBasis", r.quorumBasis(x));
        List<Object> entitled = new ArrayList<>();
        if (x.type().general()) {
            Ledger l = Ledger.replay(r.events(), x.date());
            for (Member e : r.eligibleVoters(x.date())) {
                entitled.add(Map.of("key", e.folio(), "name", e.name(), "detail", l.shares(e.folio()) + " shares"));
            }
        } else {
            for (Director d : r.directorsInOffice(x.date())) {
                entitled.add(Map.of("key", Integer.toString(d.id()), "name", d.name(), "detail", d.din().isEmpty() ? "no DIN" : "DIN " + d.din()));
            }
        }
        m.put("entitled", entitled);
        List<Object> results = new ArrayList<>();
        for (Meeting.Resolution res : x.resolutions()) {
            results.add(Map.of("for", res.count(Meeting.Vote.FOR), "against", res.count(Meeting.Vote.AGAINST),
                    "abstain", res.count(Meeting.Vote.ABSTAIN), "passed", res.passed()));
        }
        m.put("results", results);
        return m;
    }

    // ---------- field helpers ----------

    private static String orDefault(String s, String d) {
        return s == null || s.isBlank() ? d : s.trim().toUpperCase();
    }

    static BigDecimal dec(Map<String, Object> m, String k, String fallback) {
        String s = str(m, k).trim();
        try {
            return new BigDecimal(s.isEmpty() ? fallback : s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(k + " must be a number");
        }
    }

    static long longValue(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null || (v instanceof String s && s.isBlank())) {
            return 0;
        }
        try {
            if (v instanceof BigDecimal d) {
                return d.longValueExact();
            }
            if (v instanceof String s) {
                return Long.parseLong(s.trim());
            }
        } catch (ArithmeticException | NumberFormatException e) {
            // fall through to the error below
        }
        throw new IllegalArgumentException(k + " must be a whole number");
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object o) {
        if (o instanceof Map) {
            return (Map<String, Object>) o;
        }
        throw new IllegalArgumentException("expected a JSON object");
    }

    static List<Object> list(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return List.of();
        }
        if (v instanceof List<?> l) {
            return new ArrayList<>(l);
        }
        throw new IllegalArgumentException(k + " must be a list");
    }

    static String str(Map<String, Object> m, String k) {
        Object v = m.get(k);
        if (v == null) {
            return "";
        }
        if (v instanceof String s) {
            return s;
        }
        if (v instanceof BigDecimal || v instanceof Boolean) {
            return v.toString();
        }
        throw new IllegalArgumentException(k + " must be text");
    }


    static int integer(Map<String, Object> m, String k, int fallback) {
        Object v = m.get(k);
        if (v == null || (v instanceof String s && s.isBlank())) {
            return fallback;
        }
        try {
            if (v instanceof BigDecimal d) {
                return d.intValueExact();
            }
            if (v instanceof String s) {
                return Integer.parseInt(s.trim());
            }
        } catch (ArithmeticException | NumberFormatException e) {
            // fall through to the error below
        }
        throw new IllegalArgumentException(k + " must be a whole number");
    }

    static LocalDate date(Map<String, Object> m, String k) {
        String s = str(m, k).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(k + " \"" + s + "\" is not a date (use YYYY-MM-DD)");
        }
    }
}
