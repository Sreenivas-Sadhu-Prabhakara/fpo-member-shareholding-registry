package openmsme.fpo.domain;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the statutory registers and meeting lists as plain tables, then
 * renders a table as a printable HTML page or as CSV. The particulars follow
 * what the Act asks each register to show; the layout is this tool's own, not
 * the prescribed form.
 */
public final class Registers {

    private Registers() {
    }

    /** A register: title, lines under the title, a header row, body rows, and lines after the table. */
    public record Sheet(String file, String title, List<String> lead, List<String> headers, List<List<String>> rows,
            List<String> tail) {
    }

    /** The registers this tool prints, keyed by the name used in the URL. */
    public static Map<String, String> kinds() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("members", "Register of members");
        m.put("allotments", "Register of share allotments");
        m.put("transfers", "Register of share transfers");
        m.put("directors", "Register of directors");
        m.put("land", "Member land holdings");
        return m;
    }

    public static Sheet build(String kind, Registry r, LocalDate today) {
        return switch (kind) {
            case "members" -> members(r, today);
            case "allotments" -> allotments(r);
            case "transfers" -> transfers(r);
            case "directors" -> directors(r);
            case "land" -> land(r, today);
            default -> throw new IllegalArgumentException("no register called " + kind);
        };
    }

    private static List<String> lead(Registry r, String extra) {
        Company c = r.company();
        List<String> l = new ArrayList<>();
        l.add((c.name().isEmpty() ? "(company name not set)" : c.name()) + (c.cin().isEmpty() ? "" : " · CIN " + c.cin()));
        if (!c.registeredOffice().isEmpty()) {
            l.add("Registered office: " + c.registeredOffice());
        }
        if (extra != null) {
            l.add(extra);
        }
        return l;
    }

    static Sheet members(Registry r, LocalDate today) {
        Ledger l = r.ledger();
        Company c = r.company();
        List<List<String>> rows = new ArrayList<>();
        for (Member m : r.members()) {
            long held = l.shares(m.folio());
            rows.add(List.of(m.folio(), m.name(), m.guardian(), m.gender().name(),
                    m.category() == Member.Category.INDIVIDUAL ? "Individual" : "Producer institution",
                    join(m.address(), m.village()), m.produce(), kyc(m), m.pan(), m.admitted().toString(),
                    Long.toString(held), ShareRange.join(l.ranges(m.folio())), Text.rupees(Math.multiplyExact(held, c.faceValuePaise())),
                    m.nominee(), m.ceased() == null ? "" : m.ceased().toString(), m.ceasedReason()));
        }
        Checker.Summary s = Checker.summary(r, today);
        return new Sheet("register-of-members", "Register of members",
                lead(r, "Face value per share ₹" + Text.rupees(c.faceValuePaise()) + " · fully paid"),
                List.of("Folio", "Name", "Father / spouse", "Gender", "Category", "Address", "Produce", "KYC", "PAN",
                        "Date of becoming member", "Shares held", "Distinctive numbers", "Amount paid (₹)", "Nominee",
                        "Date of cessation", "Reason"),
                rows, List.of("As on " + today + ": " + s.activeMembers() + " active members, " + s.ceasedMembers()
                        + " ceased; " + l.issued() + " shares issued, paid-up ₹" + Text.rupees(l.paidUpPaise()) + "."));
    }

    private static String kyc(Member m) {
        return switch (m.idType()) {
            case NONE -> "";
            case AADHAAR_LAST4 -> "Aadhaar xxxx-xxxx-" + m.idRef();
            default -> m.idType().name().replace('_', ' ').toLowerCase() + " " + m.idRef();
        };
    }

    private static String join(String a, String b) {
        return a.isEmpty() ? b : b.isEmpty() ? a : a + ", " + b;
    }

    private static String nameOf(Registry r, String folio) {
        return folio.isEmpty() ? "" : r.member(folio).name();
    }

    static Sheet allotments(Registry r) {
        List<List<String>> rows = new ArrayList<>();
        long total = 0, paid = 0;
        for (ShareEvent e : r.events()) {
            if (e.kind() != ShareEvent.Kind.ALLOTMENT) {
                continue;
            }
            total += e.shares();
            paid += e.amountPaise();
            rows.add(List.of(Integer.toString(e.number()), e.date().toString(), e.toFolio(), nameOf(r, e.toFolio()),
                    Long.toString(e.shares()), ShareRange.join(e.ranges()), Text.rupees(e.amountPaise()), e.authority(), e.note()));
        }
        return new Sheet("register-of-allotments", "Register of share allotments", lead(r, null),
                List.of("Entry", "Date of allotment", "Folio", "Allottee", "Shares", "Distinctive numbers", "Amount paid (₹)",
                        "Board resolution", "Note"),
                rows, List.of("Total allotted: " + total + " shares, ₹" + Text.rupees(paid) + "."));
    }

    static Sheet transfers(Registry r) {
        List<List<String>> rows = new ArrayList<>();
        for (ShareEvent e : r.events()) {
            if (e.kind() != ShareEvent.Kind.TRANSFER) {
                continue;
            }
            rows.add(List.of(Integer.toString(e.number()), e.date().toString(), e.fromFolio(), nameOf(r, e.fromFolio()),
                    e.toFolio(), nameOf(r, e.toFolio()), Long.toString(e.shares()), ShareRange.join(e.ranges()),
                    Text.rupees(e.amountPaise()), e.authority(), e.note()));
        }
        return new Sheet("register-of-transfers", "Register of share transfers", lead(r, null),
                List.of("Entry", "Date", "From folio", "Transferor", "To folio", "Transferee", "Shares", "Distinctive numbers",
                        "Consideration (₹)", "Board approval", "Note"),
                rows, List.of("Shares of a producer company pass only to an active member, with the board's approval."));
    }

    static Sheet directors(Registry r) {
        List<List<String>> rows = new ArrayList<>();
        for (Director d : r.directors()) {
            rows.add(List.of(Integer.toString(d.id()), d.name(), d.din(), d.folio(), d.kind().label(), d.designation(),
                    d.appointed().toString(), d.ceased() == null ? "" : d.ceased().toString(), d.ceasedReason()));
        }
        return new Sheet("register-of-directors", "Register of directors", lead(r, null),
                List.of("No.", "Name", "DIN", "Member folio", "Kind", "Designation", "Date of appointment", "Date of cessation",
                        "Reason"),
                rows, List.of());
    }

    static Sheet land(Registry r, LocalDate today) {
        List<List<String>> rows = new ArrayList<>();
        Company c = r.company();
        for (Member m : r.members()) {
            if (!m.activeOn(today)) {
                continue;
            }
            List<LandParcel> ps = m.land();
            String cls = FarmerClass.of(m, c).label();
            if (ps.isEmpty()) {
                rows.add(List.of(m.folio(), m.name(), "", "", "", "", "0", cls));
            }
            for (LandParcel p : ps) {
                rows.add(List.of(m.folio(), m.name(), p.surveyNo(), p.village(), p.areaHa().toPlainString(),
                        p.tenure().name().toLowerCase(), m.operatedHa().toPlainString(), cls));
            }
        }
        Checker.Summary s = Checker.summary(r, today);
        List<String> tail = new ArrayList<>();
        StringBuilder b = new StringBuilder("Individual members by class: ");
        for (FarmerClass f : FarmerClass.values()) {
            b.append(f.label()).append(' ').append(s.classes().get(f)).append(f == FarmerClass.OTHER ? "." : ", ");
        }
        tail.add(b.toString());
        tail.add("Classes by operated land: marginal below " + c.marginalBelowHa().toPlainString() + " ha, small below "
                + c.smallBelowHa().toPlainString() + " ha. Land as declared by the member, not verified against records.");
        return new Sheet("member-land", "Member land holdings", lead(r, "Active members as on " + today),
                List.of("Folio", "Member", "Survey no.", "Village", "Area (ha)", "Tenure", "Total operated (ha)", "Class"),
                rows, tail);
    }

    /** Attendance sheet for a meeting: everyone entitled, with a signature column for the paper copy. */
    public static Sheet attendance(Registry r, Meeting m) {
        List<List<String>> rows = new ArrayList<>();
        int i = 0;
        if (m.type().general()) {
            Ledger l = Ledger.replay(r.events(), m.date());
            for (Member x : r.eligibleVoters(m.date())) {
                rows.add(List.of(Integer.toString(++i), x.folio(), x.name(), x.village(), Long.toString(l.shares(x.folio())),
                        m.present().contains(x.folio()) ? "Present" : "", ""));
            }
        } else {
            for (Director d : r.directorsInOffice(m.date())) {
                rows.add(List.of(Integer.toString(++i), d.din(), d.name(), d.designation(), "",
                        m.present().contains(Integer.toString(d.id())) ? "Present" : "", ""));
            }
        }
        int q = r.quorum(m);
        String quorum = q == 0 ? "No members on this date."
                : m.present().isEmpty() ? "Quorum " + q + " (" + r.quorumBasis(m) + "); nobody is marked present yet."
                : "Present " + m.present().size() + " of " + rows.size()
                + "; quorum " + q + " (" + r.quorumBasis(m) + ")" + (m.present().size() >= q ? " — met." : " — NOT met.");
        return new Sheet("attendance-" + m.date() + "-" + m.type().name().toLowerCase(), "Attendance — "
                + m.type().label() + ", " + m.date(), lead(r, m.venue().isEmpty() ? null : "Venue: " + m.venue()),
                m.type().general()
                        ? List.of("#", "Folio", "Member", "Village", "Shares on the day", "Marked present", "Signature")
                        : List.of("#", "DIN", "Director", "Designation", "", "Marked present", "Signature"),
                rows, List.of(quorum));
    }

    /** Voting list: one row per person present, one column per resolution, with the tally and result. */
    public static Sheet voting(Registry r, Meeting m) {
        List<String> headers = new ArrayList<>(List.of("#", m.type().general() ? "Folio" : "DIN", "Name"));
        for (Meeting.Resolution res : m.resolutions()) {
            headers.add("R" + res.number());
        }
        List<List<String>> rows = new ArrayList<>();
        int i = 0;
        for (String p : m.presentInOrder()) {
            List<String> row = new ArrayList<>();
            row.add(Integer.toString(++i));
            if (m.type().general()) {
                row.add(p);
                row.add(r.member(p).name());
            } else {
                Director d = r.director(Integer.parseInt(p));
                row.add(d.din());
                row.add(d.name());
            }
            for (Meeting.Resolution res : m.resolutions()) {
                Meeting.Vote v = res.voteOf(p);
                row.add(v == null ? "" : v.name().toLowerCase());
            }
            rows.add(row);
        }
        List<String> tail = new ArrayList<>();
        for (Meeting.Resolution res : m.resolutions()) {
            tail.add("R" + res.number() + " (" + res.kind().name().toLowerCase() + "): " + res.text() + " — for "
                    + res.count(Meeting.Vote.FOR) + ", against " + res.count(Meeting.Vote.AGAINST) + ", abstain "
                    + res.count(Meeting.Vote.ABSTAIN) + " — " + (res.passed() ? "PASSED" : "NOT PASSED"));
        }
        if (m.type().general()) {
            tail.add("One member, one vote. Special resolution: votes for at least three times the votes against (section 114).");
        }
        return new Sheet("voting-" + m.date() + "-" + m.type().name().toLowerCase(), "Voting list — " + m.type().label()
                + ", " + m.date(), lead(r, null), headers, rows, tail);
    }

    // ---------- rendering ----------

    public static String csv(Sheet s) {
        StringBuilder b = new StringBuilder();
        line(b, s.headers());
        for (List<String> row : s.rows()) {
            line(b, row);
        }
        return b.toString();
    }

    private static void line(StringBuilder b, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                b.append(',');
            }
            String c = cells.get(i);
            // A leading = + - @ would run as a formula when the file is opened in a spreadsheet.
            if (!c.isEmpty() && "=+-@".indexOf(c.charAt(0)) >= 0) {
                c = "'" + c;
            }
            if (c.contains(",") || c.contains("\"") || c.contains("\n")) {
                c = "\"" + c.replace("\"", "\"\"") + "\"";
            }
            b.append(c);
        }
        b.append("\r\n");
    }

    public static String html(Sheet s, LocalDate today) {
        StringBuilder b = new StringBuilder();
        b.append("<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">")
                .append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .append("<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'self'; style-src 'self'; script-src 'self'\">")
                .append("<title>").append(esc(s.title())).append("</title>")
                .append("<link rel=\"stylesheet\" href=\"/assets/style.css\"><link rel=\"stylesheet\" href=\"/assets/accent.css\">")
                .append("<link rel=\"stylesheet\" href=\"/assets/app.css\"></head><body class=\"sheet\"><main class=\"wrap\">");
        b.append("<h1>").append(esc(s.title())).append("</h1>");
        for (String l : s.lead()) {
            b.append("<p>").append(esc(l)).append("</p>");
        }
        b.append("<div class=\"tablewrap\"><table class=\"register\"><thead><tr>");
        for (String h : s.headers()) {
            b.append("<th>").append(esc(h)).append("</th>");
        }
        b.append("</tr></thead><tbody>");
        if (s.rows().isEmpty()) {
            b.append("<tr><td colspan=\"").append(s.headers().size()).append("\">No entries.</td></tr>");
        }
        for (List<String> row : s.rows()) {
            b.append("<tr>");
            for (String c : row) {
                b.append("<td>").append(esc(c)).append("</td>");
            }
            b.append("</tr>");
        }
        b.append("</tbody></table></div>");
        for (String t : s.tail()) {
            b.append("<p>").append(esc(t)).append("</p>");
        }
        b.append("<p class=\"legend\">Printed ").append(today)
                .append(" from FPO Member &amp; Shareholding Registry (Open MSME). Check against the Act and your articles before signing.</p>")
                .append("</main></body></html>\n");
        return b.toString();
    }

    static String esc(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '&' -> b.append("&amp;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }
}
