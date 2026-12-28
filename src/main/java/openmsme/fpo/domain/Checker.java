package openmsme.fpo.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The audit pass over the registry: what the Companies Act requires, what the
 * FPO scheme norms expect, and what the articles leave to the company. Each
 * finding says which of the three it comes from.
 */
public final class Checker {

    private Checker() {
    }

    /** Head counts and share totals on a day, for the dashboard and the scheme checks. */
    public record Summary(int activeMembers, int ceasedMembers, int individuals, int institutions, int women,
            Map<FarmerClass, Integer> classes, long issued, long paidUpPaise, int directorsInOffice,
            BigDecimal smallMarginalPercent, BigDecimal womenPercent) {
    }

    public static Summary summary(Registry r, LocalDate day) {
        Ledger l = Ledger.replay(r.events(), day);
        int active = 0, ceased = 0, ind = 0, inst = 0, women = 0, sm = 0;
        Map<FarmerClass, Integer> classes = new EnumMap<>(FarmerClass.class);
        for (FarmerClass c : FarmerClass.values()) {
            classes.put(c, 0);
        }
        for (Member m : r.members()) {
            if (!m.activeOn(day)) {
                if (m.isCeased()) {
                    ceased++;
                }
                continue;
            }
            active++;
            if (m.category() == Member.Category.PRODUCER_INSTITUTION) {
                inst++;
                continue;
            }
            ind++;
            if (m.gender() == Member.Gender.F) {
                women++;
            }
            FarmerClass c = FarmerClass.of(m, r.company());
            classes.merge(c, 1, Integer::sum);
            if (c.smallOrMarginal()) {
                sm++;
            }
        }
        return new Summary(active, ceased, ind, inst, women, classes, l.issued(), l.paidUpPaise(),
                r.directorsInOffice(day).size(), percent(sm, ind), percent(women, ind));
    }

    static BigDecimal percent(long part, long whole) {
        if (whole == 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(part).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(whole), 1, RoundingMode.HALF_UP);
    }

    public static List<Finding> check(Registry r, LocalDate today) {
        List<Finding> out = new ArrayList<>();
        Company c = r.company();
        if (c.name().isEmpty()) {
            out.add(warn(Finding.Source.ARTICLES, "Enter the company's name, CIN and incorporation date under Company."));
        }
        Summary s = summary(r, today);
        Ledger l = Ledger.replay(r.events(), today);

        board(r, c, today, out);
        agm(r, c, today, out);
        meetings(r, today, out);
        int fourth = ProducerRules.oneFourth(s.activeMembers());
        if (c.generalQuorum() > 0 && c.generalQuorum() < fourth) {
            out.add(warn(Finding.Source.ACT, "The general-meeting quorum of " + c.generalQuorum() + " saved under Company is below "
                    + "one-fourth of the " + s.activeMembers() + " members. The articles can only require more (section 378Y), so "
                    + fourth + " is used."));
        }

        List<String> noShares = new ArrayList<>(), noKyc = new ArrayList<>(), noNominee = new ArrayList<>(),
                nomineeLate = new ArrayList<>();
        List<String> heavy = new ArrayList<>();
        for (Member m : r.members()) {
            if (!m.activeOn(today)) {
                continue;
            }
            long held = l.shares(m.folio());
            if (held == 0) {
                noShares.add(m.folio());
            }
            if (m.idType() == Member.IdType.NONE) {
                noKyc.add(m.folio());
            }
            if (m.nominee().isEmpty() && m.category() == Member.Category.INDIVIDUAL) {
                LocalDate due = ProducerRules.nominationDue(m.admitted());
                (today.isAfter(due) ? nomineeLate : noNominee).add(m.folio() + " (by " + due + ")");
            }
            if (l.issued() > 0 && percent(held, l.issued()).compareTo(c.maxHoldingPercent()) > 0) {
                heavy.add(m.folio() + " (" + percent(held, l.issued()) + "%)");
            }
        }
        if (!noShares.isEmpty()) {
            out.add(warn(Finding.Source.ARTICLES, noShares.size() + " active member(s) hold no shares: " + list(noShares)
                    + ". A member of a producer company is a shareholder; allot at least one share or record cessation."));
        }
        if (!noKyc.isEmpty()) {
            out.add(warn(Finding.Source.ARTICLES, noKyc.size() + " member(s) have no KYC document noted: " + list(noKyc) + "."));
        }
        if (!nomineeLate.isEmpty()) {
            out.add(warn(Finding.Source.ACT, nomineeLate.size() + " member(s) have no nominee recorded and the three months from "
                    + "becoming a member are over (section 378ZD(3)): " + list(nomineeLate) + "."));
        }
        if (!noNominee.isEmpty()) {
            out.add(new Finding(Finding.Severity.INFO, Finding.Source.ACT, noNominee.size() + " member(s) have still to nominate, "
                    + "within three months of becoming a member (section 378ZD(3)): " + list(noNominee) + "."));
        }

        // FPO scheme norms: user-editable thresholds, never blockers.
        if (s.activeMembers() < c.schemeMinMembers()) {
            out.add(warn(Finding.Source.SCHEME, s.activeMembers() + " active members, below the " + c.schemeMinMembers()
                    + " set for the FPO scheme (check current guidelines for your area)."));
        }
        if (!heavy.isEmpty()) {
            out.add(warn(Finding.Source.SCHEME, "Holding above " + c.maxHoldingPercent().stripTrailingZeros().toPlainString()
                    + "% of issued shares: " + list(heavy) + "."));
        }
        if (s.individuals() > 0 && s.smallMarginalPercent().compareTo(c.smallMarginalMinPercent()) < 0) {
            out.add(warn(Finding.Source.SCHEME, "Small, marginal and landless farmers are " + s.smallMarginalPercent()
                    + "% of individual members, below the " + c.smallMarginalMinPercent().stripTrailingZeros().toPlainString()
                    + "% set."));
        }
        return out;
    }

    private static void board(Registry r, Company c, LocalDate today, List<Finding> out) {
        List<Director> board = r.directorsInOffice(today);
        if (board.size() < c.minDirectors() || board.size() > c.maxDirectors()) {
            out.add(block(Finding.Source.ACT, board.size() + " director(s) in office; a producer company's board must have "
                    + c.minDirectors() + " to " + c.maxDirectors() + " directors."));
        }
        for (Director d : board) {
            if (d.din().isEmpty()) {
                out.add(warn(Finding.Source.ACT, d.name() + " has no DIN recorded; a director needs one (section 152(3))."));
            }
            if (d.kind() == Director.Kind.ELECTED) {
                Member m = r.member(d.folio());
                if (!m.activeOn(today)) {
                    out.add(block(Finding.Source.ACT, "Director " + d.name() + " is elected from the members but "
                            + m.folio() + " is not an active member."));
                }
            }
        }
        int ceos = 0;
        for (Director d : board) {
            if (d.kind() == Director.Kind.CHIEF_EXECUTIVE) {
                ceos++;
            }
        }
        if (ceos > 1) {
            out.add(warn(Finding.Source.ARTICLES, ceos + " chief executives recorded in office at once."));
        }
    }

    /** AGM timing under section 378ZA; the last AGM held decides when the next is due. */
    private static void agm(Registry r, Company c, LocalDate today, List<Finding> out) {
        LocalDate first = null, last = null;
        for (Meeting m : r.meetings()) {
            if (m.type() != Meeting.Type.AGM || m.date().isAfter(today)) {
                continue;
            }
            first = first == null || m.date().isBefore(first) ? m.date() : first;
            last = last == null || m.date().isAfter(last) ? m.date() : last;
        }
        LocalDate firstDue = c.incorporated() == null ? null : ProducerRules.firstAgmDue(c.incorporated());
        if (last == null) {
            if (firstDue == null) {
                return;
            }
            if (today.isAfter(firstDue)) {
                out.add(block(Finding.Source.ACT, "No AGM is recorded. The first AGM was due by " + firstDue
                        + ", ninety days from incorporation (section 378ZA(2)); the Registrar cannot extend it. If it was held, add it under Meetings."));
            } else {
                out.add(new Finding(Finding.Severity.INFO, Finding.Source.ACT, "The first AGM is due by " + firstDue
                        + ", ninety days from incorporation (section 378ZA(2))."));
            }
            return;
        }
        if (firstDue != null && first.isAfter(firstDue)) {
            out.add(new Finding(Finding.Severity.INFO, Finding.Source.ACT, "The earliest AGM recorded is of " + first
                    + "; the first was due by " + firstDue + " (section 378ZA(2)). If an earlier one was held, add it under Meetings."));
        }
        LocalDate due = ProducerRules.nextAgmDue(last);
        String rule = " (section 378ZA(1): one in each year, and not more than fifteen months after the last, held on " + last + ").";
        if (today.isAfter(due)) {
            out.add(block(Finding.Source.ACT, "No AGM is recorded after " + last + "; one was due by " + due + rule));
        } else {
            out.add(new Finding(Finding.Severity.INFO, Finding.Source.ACT, "The next AGM is due by " + due + rule));
        }
    }

    private static void meetings(Registry r, LocalDate today, List<Finding> out) {
        for (Meeting m : r.meetings()) {
            String name = m.type().label() + " of " + m.date();
            int q = r.quorum(m);
            if (m.date().isAfter(today)) {
                // Recorded ahead, say to print the attendance sheet: nothing has been transacted to challenge yet.
                out.add(new Finding(Finding.Severity.INFO, Finding.Source.ACT, name + ": not held yet; it will need " + q
                        + " present (" + r.quorumBasis(m) + ")."));
            } else if (m.present().size() < q) {
                out.add(block(Finding.Source.ACT, name + ": " + m.present().size() + " present, quorum is " + q + " ("
                        + r.quorumBasis(m) + "); business transacted is open to challenge."));
            }
            for (Meeting.Resolution res : m.resolutions()) {
                if (res.votes().isEmpty()) {
                    out.add(warn(Finding.Source.ARTICLES, name + ": resolution " + res.number() + " has no votes recorded."));
                }
            }
        }
    }

    private static String list(List<String> xs) {
        if (xs.size() <= 10) {
            return String.join(", ", xs);
        }
        return String.join(", ", xs.subList(0, 10)) + " and " + (xs.size() - 10) + " more";
    }

    private static Finding warn(Finding.Source s, String msg) {
        return new Finding(Finding.Severity.WARNING, s, msg);
    }

    private static Finding block(Finding.Source s, String msg) {
        return new Finding(Finding.Severity.BLOCKER, s, msg);
    }
}
