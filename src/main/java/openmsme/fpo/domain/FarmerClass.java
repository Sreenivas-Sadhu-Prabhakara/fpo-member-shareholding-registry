package openmsme.fpo.domain;

import java.math.BigDecimal;

/** Size class by operated land, with the limits the company has set. */
public enum FarmerClass {
    LANDLESS("Landless"), MARGINAL("Marginal"), SMALL("Small"), OTHER("Other");

    private final String label;

    FarmerClass(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean smallOrMarginal() {
        return this != OTHER;
    }

    public static FarmerClass of(Member m, Company c) {
        if (m.category() == Member.Category.PRODUCER_INSTITUTION) {
            return OTHER;
        }
        BigDecimal ha = m.operatedHa();
        if (ha.signum() == 0) {
            return LANDLESS;
        }
        if (ha.compareTo(c.marginalBelowHa()) < 0) {
            return MARGINAL;
        }
        return ha.compareTo(c.smallBelowHa()) < 0 ? SMALL : OTHER;
    }
}
