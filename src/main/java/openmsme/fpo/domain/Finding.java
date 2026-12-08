package openmsme.fpo.domain;

/** One result of the checks: a statutory problem (blocker) or something to look at (warning). */
public record Finding(Severity severity, Source source, String message) {

    public enum Severity { BLOCKER, WARNING, INFO }

    /** Where the rule behind a finding comes from, so a scheme norm is never mistaken for the Act. */
    public enum Source {
        ACT("Companies Act"), SCHEME("FPO scheme norm"), ARTICLES("Articles / tool check");

        private final String label;

        Source(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }
}
