package openmsme.fpo.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;

/** A small producer company used across the tests. */
final class Fixtures {

    static final LocalDate INC = LocalDate.of(2024, 6, 1);

    private Fixtures() {
    }

    static Registry company() {
        Registry r = new Registry();
        r.company().set("Kaveri Valley Farmer Producer Company Limited", "U01400KA2024PTC123456", "Mandya", INC,
                MonthDay.of(3, 31), 100_00, 5, 5, 15, 300, new BigDecimal("10"), new BigDecimal("50"),
                new BigDecimal("1"), new BigDecimal("2"));
        return r;
    }

    static Member member(Registry r, String name, Member.Gender g, String landHa) {
        Member m = r.admit();
        m.particulars(name, "", g, Member.Category.INDIVIDUAL, "", "Hosahalli", "", "paddy", Member.IdType.AADHAAR_LAST4,
                "1234", "", "Spouse", INC);
        if (landHa != null) {
            m.addLand(new LandParcel("S" + r.nextFolio(), "Hosahalli", new BigDecimal(landHa), LandParcel.Tenure.OWNED));
        }
        return r.add(m);
    }

    /** n members, each allotted 10 shares on incorporation. */
    static Registry withMembers(int n) {
        Registry r = company();
        for (int i = 0; i < n; i++) {
            Member m = member(r, "Farmer " + (i + 1), i % 2 == 0 ? Member.Gender.F : Member.Gender.M, "0.8");
            r.allot(m.folio(), INC, 10, "BR-1", "");
        }
        return r;
    }

    static Director director(Registry r, String folio, String din) {
        Director d = r.newDirector();
        d.particulars(din, r.member(folio).name(), folio, Director.Kind.ELECTED, "", INC);
        return r.add(d);
    }
}
