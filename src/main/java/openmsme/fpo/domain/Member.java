package openmsme.fpo.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * One member of the producer company: who they are, how they are identified,
 * the land they farm, and when they joined or left. Shares are not held here;
 * they come from replaying the share ledger.
 */
public final class Member {

    public enum Category {
        INDIVIDUAL, PRODUCER_INSTITUTION;

        public static Category parse(String s) {
            String c = Text.clean(s).toUpperCase();
            return c.isEmpty() ? INDIVIDUAL : valueOf(c);
        }
    }

    public enum Gender { F, M, O, NA }

    /** The identity document noted for KYC. Only the last four digits of an Aadhaar number are kept. */
    public enum IdType {
        AADHAAR_LAST4, VOTER_ID, RATION_CARD, KISAN_CREDIT_CARD, OTHER, NONE;

        public static IdType parse(String s) {
            String c = Text.clean(s).toUpperCase();
            return c.isEmpty() ? NONE : valueOf(c);
        }
    }

    private final String folio;
    private String name;
    private String guardian;
    private Gender gender;
    private Category category;
    private String address;
    private String village;
    private String phone;
    private String produce;
    private IdType idType;
    private String idRef;
    private String pan;
    private String nominee;
    private LocalDate admitted;
    private LocalDate ceased;
    private String ceasedReason = "";
    private final List<LandParcel> land = new ArrayList<>();

    public Member(String folio) {
        this.folio = folio;
    }

    public String folio() { return folio; }
    public String name() { return name; }
    public String guardian() { return guardian; }
    public Gender gender() { return gender; }
    public Category category() { return category; }
    public String address() { return address; }
    public String village() { return village; }
    public String phone() { return phone; }
    public String produce() { return produce; }
    public IdType idType() { return idType; }
    public String idRef() { return idRef; }
    public String pan() { return pan; }
    public String nominee() { return nominee; }
    public LocalDate admitted() { return admitted; }
    public LocalDate ceased() { return ceased; }
    public String ceasedReason() { return ceasedReason; }
    public List<LandParcel> land() { return List.copyOf(land); }

    /** A member on {@code day}: admitted on or before it and not ceased on or before it. */
    public boolean activeOn(LocalDate day) {
        return admitted != null && !admitted.isAfter(day) && (ceased == null || ceased.isAfter(day));
    }

    public boolean isCeased() {
        return ceased != null;
    }

    /** Sets the particulars, validating each one. */
    public void particulars(String name, String guardian, Gender gender, Category category, String address,
            String village, String phone, String produce, IdType idType, String idRef, String pan, String nominee,
            LocalDate admitted) {
        this.name = Text.required("member name", name);
        this.guardian = Text.clean(guardian);
        this.gender = gender == null ? Gender.NA : gender;
        this.category = category == null ? Category.INDIVIDUAL : category;
        this.address = Text.clean(address);
        this.village = Text.clean(village);
        String ph = Text.clean(phone).replaceAll("[ -]", "");
        if (!ph.isEmpty() && !ph.matches("(\\+?91)?[6-9][0-9]{9}")) {
            throw new IllegalArgumentException("mobile number should be 10 digits starting 6 to 9");
        }
        this.phone = ph;
        this.produce = Text.clean(produce);
        this.idType = idType == null ? IdType.NONE : idType;
        String ref = Text.clean(idRef);
        if (this.idType == IdType.AADHAAR_LAST4) {
            // Keeping a full Aadhaar number creates obligations a small company should not take on.
            if (!ref.matches("[0-9]{4}")) {
                throw new IllegalArgumentException("for Aadhaar, record only the last four digits");
            }
        } else if (this.idType != IdType.NONE && ref.isEmpty()) {
            throw new IllegalArgumentException("enter the document number for the chosen ID");
        }
        this.idRef = this.idType == IdType.NONE ? "" : ref;
        String p = Text.clean(pan).toUpperCase();
        if (!p.isEmpty() && !p.matches("[A-Z]{5}[0-9]{4}[A-Z]")) {
            throw new IllegalArgumentException("PAN should be 10 characters, like ABCDE1234F");
        }
        this.pan = p;
        this.nominee = Text.clean(nominee);
        if (admitted == null) {
            throw new IllegalArgumentException("date of admission is required");
        }
        if (ceased != null && ceased.isBefore(admitted)) {
            throw new IllegalArgumentException("admission cannot be after the date the member ceased");
        }
        this.admitted = admitted;
    }

    public void addLand(LandParcel p) {
        for (LandParcel q : land) {
            if (q.surveyNo().equalsIgnoreCase(p.surveyNo()) && q.village().equalsIgnoreCase(p.village())) {
                throw new IllegalArgumentException("survey number " + p.surveyNo() + " is already recorded for this member");
            }
        }
        land.add(p);
    }

    public void removeLand(int index) {
        if (index < 0 || index >= land.size()) {
            throw new IllegalArgumentException("no such land entry");
        }
        land.remove(index);
    }

    void cease(LocalDate on, String reason) {
        if (on.isBefore(admitted)) {
            throw new IllegalArgumentException("a member cannot cease before being admitted");
        }
        String why = Text.required("reason for cessation", reason);
        this.ceased = on;
        this.ceasedReason = why;
    }

    void restoreCessation(LocalDate on, String reason) {
        this.ceased = on;
        this.ceasedReason = reason == null ? "" : reason;
    }

    /** Hectares farmed, owned plus leased plus sharecropped. */
    public BigDecimal operatedHa() {
        BigDecimal t = BigDecimal.ZERO;
        for (LandParcel p : land) {
            t = t.add(p.areaHa());
        }
        return t;
    }

    public BigDecimal ownedHa() {
        BigDecimal t = BigDecimal.ZERO;
        for (LandParcel p : land) {
            if (p.tenure() == LandParcel.Tenure.OWNED) {
                t = t.add(p.areaHa());
            }
        }
        return t;
    }
}
