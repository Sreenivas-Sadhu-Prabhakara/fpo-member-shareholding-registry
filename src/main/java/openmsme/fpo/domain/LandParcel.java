package openmsme.fpo.domain;

import java.math.BigDecimal;

/** One piece of land a member farms, as the member declared it. */
public record LandParcel(String surveyNo, String village, BigDecimal areaHa, Tenure tenure) {

    public enum Tenure {
        OWNED, LEASED, SHARECROPPED;

        public static Tenure parse(String s) {
            try {
                return valueOf(Text.clean(s).toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("tenure must be OWNED, LEASED or SHARECROPPED");
            }
        }
    }

    /** One acre in hectares (international acre). */
    public static final BigDecimal HA_PER_ACRE = new BigDecimal("0.40468564224");

    public LandParcel {
        surveyNo = Text.required("survey number", surveyNo);
        village = Text.clean(village);
        if (areaHa == null || areaHa.signum() <= 0) {
            throw new IllegalArgumentException("land area must be more than zero");
        }
        if (tenure == null) {
            tenure = Tenure.OWNED;
        }
    }

    /** Builds a parcel from an area in hectares or acres; acres are converted and kept to four decimals. */
    public static LandParcel of(String surveyNo, String village, String area, String unit, String tenure) {
        BigDecimal a;
        try {
            a = new BigDecimal(Text.clean(area));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("land area must be a number");
        }
        String u = Text.clean(unit).toLowerCase();
        if (u.startsWith("ac")) {
            a = a.multiply(HA_PER_ACRE).setScale(4, java.math.RoundingMode.HALF_UP);
        } else if (!u.isEmpty() && !u.startsWith("ha")) {
            throw new IllegalArgumentException("land unit must be ha or acre");
        }
        return new LandParcel(surveyNo, village, a.stripTrailingZeros(), Tenure.parse(tenure.isBlank() ? "OWNED" : tenure));
    }
}
