package openmsme.fpo.domain;

/** Small text helpers shared by the domain. */
public final class Text {

    private Text() {
    }

    /** Trims and collapses inner whitespace; null becomes empty. */
    public static String clean(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ");
    }

    public static String required(String what, String s) {
        String c = clean(s);
        if (c.isEmpty()) {
            throw new IllegalArgumentException(what + " is required");
        }
        return c;
    }

    /** Rupees with paise from integer paise, Indian digit grouping: 1,23,456.00. */
    public static String rupees(long paise) {
        boolean neg = paise < 0;
        long p = Math.abs(paise);
        String whole = Long.toString(p / 100);
        StringBuilder b = new StringBuilder();
        int n = whole.length();
        for (int i = 0; i < n; i++) {
            b.append(whole.charAt(i));
            int left = n - 1 - i;
            if (left > 0 && (left == 3 || (left > 3 && (left - 3) % 2 == 0))) {
                b.append(',');
            }
        }
        return (neg ? "-" : "") + b + String.format(".%02d", p % 100);
    }

    /** Parses "100", "100.5" or "1,00,000.50" rupees into paise exactly; more than two decimals is refused. */
    public static long paise(String rupees) {
        String s = clean(rupees).replace(",", "");
        if (s.isEmpty()) {
            return 0;
        }
        if (!s.matches("-?[0-9]+(\\.[0-9]{1,2})?")) {
            throw new IllegalArgumentException("amount should be rupees with at most two decimals, like 100 or 100.50");
        }
        return new java.math.BigDecimal(s).movePointRight(2).longValueExact();
    }
}
