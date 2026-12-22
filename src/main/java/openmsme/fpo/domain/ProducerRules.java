package openmsme.fpo.domain;

import java.time.LocalDate;

/**
 * The producer-company rules on quorum, annual general meetings and nomination,
 * Companies Act 2013, Chapter XXIA, inserted by the Companies (Amendment) Act,
 * 2020 (text read 22 December 2026):
 * https://prsindia.org/files/bills_acts/bills_parliament/2020/Companies%20(Amendment)%20Act,%202020.pdf
 *
 * They apply in place of sections 96, 103 and 174, which are for other
 * companies. The Corporate Laws (Amendment) Bill, 2026 would change the general
 * quorum and the AGM dates; it is not law, so it is not used here.
 */
public final class ProducerRules {

    /** Section 378V(4): one-third of the directors, subject to a minimum of three. */
    public static final int BOARD_QUORUM_MINIMUM = 3;
    /** Section 378ZA(2). */
    public static final int FIRST_AGM_DAYS = 90;
    /** Section 378ZA(1): the most that may pass between two AGMs. */
    public static final int AGM_GAP_MONTHS = 15;
    /** Section 378ZD(3). */
    public static final int NOMINATION_MONTHS = 3;

    private ProducerRules() {
    }

    public static int boardQuorum(int directors) {
        return Math.max(BOARD_QUORUM_MINIMUM, (directors + 2) / 3);
    }

    /** Sections 378Y and 378ZA(9): one-fourth of the members, rounded up; the articles can only ask for more. */
    public static int generalQuorum(int members, int articles) {
        return Math.max(oneFourth(members), articles);
    }

    public static int oneFourth(int members) {
        return (members + 3) / 4;
    }

    public static LocalDate firstAgmDue(LocalDate incorporated) {
        return incorporated.plusDays(FIRST_AGM_DAYS);
    }

    /** An AGM in each year (read as the calendar year) and not more than fifteen months after the last. */
    public static LocalDate nextAgmDue(LocalDate last) {
        LocalDate gap = last.plusMonths(AGM_GAP_MONTHS);
        LocalDate yearEnd = LocalDate.of(last.getYear() + 1, 12, 31);
        return gap.isBefore(yearEnd) ? gap : yearEnd;
    }

    public static LocalDate nominationDue(LocalDate admitted) {
        return admitted.plusMonths(NOMINATION_MONTHS);
    }
}
