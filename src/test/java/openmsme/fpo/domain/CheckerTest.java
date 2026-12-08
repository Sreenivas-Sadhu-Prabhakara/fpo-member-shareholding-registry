package openmsme.fpo.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;

import org.junit.jupiter.api.Test;

class CheckerTest {

    private static boolean has(List<Finding> fs, Finding.Severity s, String text) {
        for (Finding f : fs) {
            if (f.severity() == s && f.message().contains(text)) {
                return true;
            }
        }
        return false;
    }

    private static Registry healthy() {
        Registry r = Fixtures.withMembers(6);
        for (int i = 1; i <= 5; i++) {
            Fixtures.director(r, String.format("M%04d", i), "0000000" + i);
        }
        Meeting agm = r.addMeeting(Meeting.Type.AGM, LocalDate.of(2024, 8, 20), "", "");
        r.setAttendance(agm.id(), List.of("M0001", "M0002", "M0003", "M0004", "M0005"));
        return r;
    }

    @Test
    void boardOutsideFiveToFifteenBlocks() {
        Registry r = Fixtures.withMembers(6);
        LocalDate today = LocalDate.of(2024, 7, 1);
        assertTrue(has(Checker.check(r, today), Finding.Severity.BLOCKER, "0 director(s) in office"));
        for (int i = 1; i <= 5; i++) {
            Fixtures.director(r, String.format("M%04d", i), "0000000" + i);
        }
        assertFalse(has(Checker.check(r, today), Finding.Severity.BLOCKER, "director(s) in office"));
    }

    @Test
    void electedDirectorWhoCeasedAsMemberBlocks() {
        Registry r = healthy();
        LocalDate d = LocalDate.of(2024, 9, 1);
        // Recorded out of order on purpose: the member record says ceased while still a director.
        r.transfer("M0005", "M0006", d, 10, "", 0, "BM", "");
        Registry.restoreMemberCessation(r.member("M0005"), d, "left");
        assertTrue(has(Checker.check(r, d.plusDays(1)), Finding.Severity.BLOCKER, "M0005 is not an active member"));
    }

    @Test
    void agmDueSixMonthsAfterYearEndOrFifteenMonthsAfterTheLast() {
        Registry r = healthy();
        // AGM held 2024-08-20; next year end 2025-03-31: six months gives 2025-09-30, 15 months gives 2025-11-20.
        assertEquals(LocalDate.of(2025, 9, 30), Checker.agmDue(r, LocalDate.of(2025, 3, 31)));
        assertTrue(has(Checker.check(r, LocalDate.of(2025, 6, 1)), Finding.Severity.INFO, "due by 2025-09-30"));
        assertTrue(has(Checker.check(r, LocalDate.of(2025, 10, 1)), Finding.Severity.BLOCKER, "was due by 2025-09-30"));
        r.addMeeting(Meeting.Type.AGM, LocalDate.of(2025, 9, 25), "", "");
        assertFalse(has(Checker.check(r, LocalDate.of(2025, 10, 1)), Finding.Severity.BLOCKER, "was due by"));
    }

    @Test
    void fifteenMonthGapCanComeFirst() {
        Registry r = healthy();
        r.addMeeting(Meeting.Type.AGM, LocalDate.of(2025, 1, 10), "", "");
        assertEquals(LocalDate.of(2025, 9, 30), Checker.agmDue(r, LocalDate.of(2025, 3, 31)));
        Registry s = healthy();
        s.deleteMeeting(1);
        s.addMeeting(Meeting.Type.AGM, LocalDate.of(2024, 6, 15), "", "");
        assertEquals(LocalDate.of(2025, 9, 15), Checker.agmDue(s, LocalDate.of(2025, 3, 31)));
    }

    @Test
    void firstAgmWithinNinetyDaysIsFlaggedForChecking() {
        Registry r = Fixtures.withMembers(2);
        assertTrue(has(Checker.check(r, LocalDate.of(2024, 10, 1)), Finding.Severity.WARNING, "ninety days"));
        assertFalse(has(Checker.check(r, LocalDate.of(2024, 8, 1)), Finding.Severity.WARNING, "ninety days"));
    }

    @Test
    void meetingWithoutQuorumBlocks() {
        Registry r = healthy();
        Meeting egm = r.addMeeting(Meeting.Type.EGM, LocalDate.of(2024, 9, 1), "", "");
        r.setAttendance(egm.id(), List.of("M0001", "M0002"));
        assertTrue(has(Checker.check(r, LocalDate.of(2024, 9, 2)), Finding.Severity.BLOCKER, "2 present, quorum is 5"));
    }

    @Test
    void unsetGeneralQuorumIsAWarning() {
        Registry r = healthy();
        Company c = r.company();
        c.set(c.name(), c.cin(), "", c.incorporated(), c.yearEnd(), c.faceValuePaise(), 0, 5, 15, 300,
                c.maxHoldingPercent(), c.smallMarginalMinPercent(), c.marginalBelowHa(), c.smallBelowHa());
        assertTrue(has(Checker.check(r, LocalDate.of(2024, 9, 2)), Finding.Severity.WARNING, "set the general-meeting quorum"));
    }

    @Test
    void schemeNormsAreWarningsWithTheirSource() {
        Registry r = healthy();
        r.allot("M0001", LocalDate.of(2024, 9, 1), 100, "BR", "");
        List<Finding> fs = Checker.check(r, LocalDate.of(2024, 9, 2));
        assertTrue(has(fs, Finding.Severity.WARNING, "6 active members, below the 300"));
        assertTrue(has(fs, Finding.Severity.WARNING, "M0001 (68.8%)"));
        for (Finding f : fs) {
            if (f.message().contains("below the 300")) {
                assertEquals(Finding.Source.SCHEME, f.source());
            }
        }
    }

    @Test
    void landClassesAndSmallMarginalShare() {
        Registry r = Fixtures.company();
        Fixtures.member(r, "A", Member.Gender.F, "0.5");
        Fixtures.member(r, "B", Member.Gender.M, "1.0");
        Fixtures.member(r, "C", Member.Gender.M, "2.0");
        Fixtures.member(r, "D", Member.Gender.F, null);
        Checker.Summary s = Checker.summary(r, LocalDate.of(2024, 7, 1));
        assertEquals(1, s.classes().get(FarmerClass.MARGINAL));
        assertEquals(1, s.classes().get(FarmerClass.SMALL), "1.0 ha is small, not marginal");
        assertEquals(1, s.classes().get(FarmerClass.OTHER), "2.0 ha is above small");
        assertEquals(1, s.classes().get(FarmerClass.LANDLESS));
        assertEquals(new BigDecimal("75.0"), s.smallMarginalPercent());
        assertEquals(new BigDecimal("50.0"), s.womenPercent());
    }

    @Test
    void kycAndSharelessMembersAreListed() {
        Registry r = Fixtures.withMembers(2);
        Member m = r.admit();
        m.particulars("No KYC", "", Member.Gender.M, Member.Category.INDIVIDUAL, "", "", "", "", Member.IdType.NONE, "", "",
                "", Fixtures.INC);
        r.add(m);
        List<Finding> fs = Checker.check(r, LocalDate.of(2024, 7, 1));
        assertTrue(has(fs, Finding.Severity.WARNING, "hold no shares: M0003"));
        assertTrue(has(fs, Finding.Severity.WARNING, "no KYC document noted: M0003"));
        assertTrue(has(fs, Finding.Severity.INFO, "no nominee recorded"));
    }

    @Test
    void lastYearEnd() {
        Company c = new Company();
        assertEquals(LocalDate.of(2025, 3, 31), c.lastYearEnd(LocalDate.of(2025, 3, 31)));
        assertEquals(LocalDate.of(2024, 3, 31), c.lastYearEnd(LocalDate.of(2025, 3, 30)));
        c.set("X", "", "", null, MonthDay.of(12, 31), 10_00, 0, 5, 15, 0, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ONE,
                BigDecimal.TWO);
        assertEquals(LocalDate.of(2024, 12, 31), c.lastYearEnd(LocalDate.of(2025, 6, 1)));
    }
}
