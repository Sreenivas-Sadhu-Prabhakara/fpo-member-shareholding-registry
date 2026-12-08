package openmsme.fpo.domain;

import java.time.LocalDate;

/** One person on the board, for the register of directors. */
public final class Director {

    public enum Kind {
        ELECTED("Elected from members"), CO_OPTED("Co-opted / expert"), CHIEF_EXECUTIVE("Chief executive (ex officio)");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }

        public static Kind parse(String s) {
            String c = Text.clean(s).toUpperCase();
            return c.isEmpty() ? ELECTED : valueOf(c);
        }
    }

    private final int id;
    private String din;
    private String name;
    private String folio;
    private Kind kind;
    private String designation;
    private LocalDate appointed;
    private LocalDate ceased;
    private String ceasedReason = "";

    public Director(int id) {
        this.id = id;
    }

    public int id() { return id; }
    public String din() { return din; }
    public String name() { return name; }
    public String folio() { return folio; }
    public Kind kind() { return kind; }
    public String designation() { return designation; }
    public LocalDate appointed() { return appointed; }
    public LocalDate ceased() { return ceased; }
    public String ceasedReason() { return ceasedReason; }

    public boolean inOffice(LocalDate day) {
        return appointed != null && !appointed.isAfter(day) && (ceased == null || ceased.isAfter(day));
    }

    public void particulars(String din, String name, String folio, Kind kind, String designation, LocalDate appointed) {
        String d = Text.clean(din);
        // A Director Identification Number is eight digits.
        if (!d.isEmpty() && !d.matches("[0-9]{8}")) {
            throw new IllegalArgumentException("DIN should be eight digits");
        }
        this.din = d;
        this.name = Text.required("director name", name);
        this.folio = Text.clean(folio).toUpperCase();
        this.kind = kind == null ? Kind.ELECTED : kind;
        if (this.kind == Kind.ELECTED && this.folio.isEmpty()) {
            throw new IllegalArgumentException("an elected director is elected from the members: give the member's folio");
        }
        this.designation = Text.clean(designation);
        if (appointed == null) {
            throw new IllegalArgumentException("date of appointment is required");
        }
        if (ceased != null && ceased.isBefore(appointed)) {
            throw new IllegalArgumentException("appointment cannot be after the date the director left");
        }
        this.appointed = appointed;
    }

    public void leave(LocalDate on, String reason) {
        if (on == null || on.isBefore(appointed)) {
            throw new IllegalArgumentException("a director cannot leave before being appointed");
        }
        String why = Text.required("reason for leaving", reason);
        this.ceased = on;
        this.ceasedReason = why;
    }

    void restoreLeaving(LocalDate on, String reason) {
        this.ceased = on;
        this.ceasedReason = reason == null ? "" : reason;
    }
}
