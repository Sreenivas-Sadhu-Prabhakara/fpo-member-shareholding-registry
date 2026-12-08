package openmsme.fpo.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;

/**
 * The producer company's particulars and every threshold the checks use.
 * Statutory numbers that can change, or that the articles may set, are plain
 * fields with a default so the owner can correct them; the interface labels
 * them "check current rules".
 */
public final class Company {

    private String name = "";
    private String cin = "";
    private String registeredOffice = "";
    private LocalDate incorporated;
    private MonthDay yearEnd = MonthDay.of(3, 31);
    private long faceValuePaise = 100_00;

    // Meetings: the articles set the general-meeting quorum, so there is no statutory default here.
    private int generalQuorum = 0;

    // Board strength for a producer company (Companies Act 2013, Chapter XXIA): five to fifteen directors.
    private int minDirectors = 5;
    private int maxDirectors = 15;

    // FPO scheme norms (10,000 FPOs scheme, NABARD/SFAC): user-editable, check current guidelines.
    private int schemeMinMembers = 300;
    private BigDecimal maxHoldingPercent = new BigDecimal("10");
    private BigDecimal smallMarginalMinPercent = new BigDecimal("50");

    // Agriculture Census land classes: marginal below 1 ha, small 1 to below 2 ha.
    private BigDecimal marginalBelowHa = new BigDecimal("1");
    private BigDecimal smallBelowHa = new BigDecimal("2");

    public String name() { return name; }
    public String cin() { return cin; }
    public String registeredOffice() { return registeredOffice; }
    public LocalDate incorporated() { return incorporated; }
    public MonthDay yearEnd() { return yearEnd; }
    public long faceValuePaise() { return faceValuePaise; }
    public int generalQuorum() { return generalQuorum; }
    public int minDirectors() { return minDirectors; }
    public int maxDirectors() { return maxDirectors; }
    public int schemeMinMembers() { return schemeMinMembers; }
    public BigDecimal maxHoldingPercent() { return maxHoldingPercent; }
    public BigDecimal smallMarginalMinPercent() { return smallMarginalMinPercent; }
    public BigDecimal marginalBelowHa() { return marginalBelowHa; }
    public BigDecimal smallBelowHa() { return smallBelowHa; }

    /** Replaces every particular at once, after checking each. */
    public void set(String name, String cin, String registeredOffice, LocalDate incorporated, MonthDay yearEnd,
            long faceValuePaise, int generalQuorum, int minDirectors, int maxDirectors, int schemeMinMembers,
            BigDecimal maxHoldingPercent, BigDecimal smallMarginalMinPercent, BigDecimal marginalBelowHa,
            BigDecimal smallBelowHa) {
        if (faceValuePaise <= 0) {
            throw new IllegalArgumentException("face value per share must be more than zero");
        }
        if (generalQuorum < 0 || schemeMinMembers < 0) {
            throw new IllegalArgumentException("quorum and member minimum cannot be negative");
        }
        if (minDirectors < 1 || maxDirectors < minDirectors) {
            throw new IllegalArgumentException("board strength: the minimum must be at least 1 and not above the maximum");
        }
        percent("largest holding", maxHoldingPercent);
        percent("small and marginal share", smallMarginalMinPercent);
        if (marginalBelowHa.signum() <= 0 || smallBelowHa.compareTo(marginalBelowHa) <= 0) {
            throw new IllegalArgumentException("land classes: the small-farmer limit must be above the marginal limit, both above zero");
        }
        String c = Text.clean(cin).toUpperCase();
        // A CIN is 21 characters; a producer company's starts with U (unlisted).
        if (!c.isEmpty() && !c.matches("[UL][0-9]{5}[A-Z]{2}[0-9]{4}[A-Z]{3}[0-9]{6}")) {
            throw new IllegalArgumentException("CIN should be 21 characters, like U01400KA2021PTC123456");
        }
        this.name = Text.clean(name);
        this.cin = c;
        this.registeredOffice = Text.clean(registeredOffice);
        this.incorporated = incorporated;
        this.yearEnd = yearEnd == null ? MonthDay.of(3, 31) : yearEnd;
        this.faceValuePaise = faceValuePaise;
        this.generalQuorum = generalQuorum;
        this.minDirectors = minDirectors;
        this.maxDirectors = maxDirectors;
        this.schemeMinMembers = schemeMinMembers;
        this.maxHoldingPercent = maxHoldingPercent;
        this.smallMarginalMinPercent = smallMarginalMinPercent;
        this.marginalBelowHa = marginalBelowHa;
        this.smallBelowHa = smallBelowHa;
    }

    private static void percent(String what, BigDecimal p) {
        if (p == null || p.signum() < 0 || p.compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException(what + " must be a percentage from 0 to 100");
        }
    }

    /** The last financial-year end on or before {@code day}. */
    public LocalDate lastYearEnd(LocalDate day) {
        LocalDate thisYear = yearEnd.atYear(day.getYear());
        return thisYear.isAfter(day) ? yearEnd.atYear(day.getYear() - 1) : thisYear;
    }
}
