package openmsme.fpo.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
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
    void firstAgmIsDueNinetyDaysFromIncorporation() {
        Registry r = Fixtures.withMembers(2); // incorporated 2024-06-01
        assertTrue(has(Checker.check(r, LocalDate.of(2024, 8, 30)), Finding.Severity.INFO, "first AGM is due by 2024-08-30"));
        assertTrue(has(Checker.check(r, LocalDate.of(2024, 8, 31)), Finding.Severity.BLOCKER, "first AGM was due by 2024-08-30"));
        r.addMeeting(Meeting.Type.AGM, LocalDate.of(2024, 8, 31), "", "");
        List<Finding> late = Checker.check(r, LocalDate.of(2024, 9, 1));
        assertFalse(has(late, Finding.Severity.BLOCKER, "No AGM is recorded"));
        assertTrue(has(late, Finding.Severity.INFO, "earliest AGM recorded is of 2024-08-31"));
        assertFalse(has(Checker.check(healthy(), LocalDate.of(2024, 9, 1)), Finding.Severity.INFO, "earliest AGM recorded"));
    }

    @Test
    void laterAgmIsDueFifteenMonthsAfterTheLastAndOneInEachYear() {
        Registry r = healthy(); // AGM held 2024-08-20
        assertTrue(has(Checker.check(r, LocalDate.of(2025, 11, 20)), Finding.Severity.INFO, "next AGM is due by 2025-11-20"));
        assertTrue(has(Checker.check(r, LocalDate.of(2025, 11, 21)), Finding.Severity.BLOCKER, "one was due by 2025-11-20"));
        r.addMeeting(Meeting.Type.AGM, LocalDate.of(2025, 11, 20), "", "");
        assertFalse(has(Checker.check(r, LocalDate.of(2025, 11, 21)), Finding.Severity.BLOCKER, "was due by"));
        assertEquals(LocalDate.of(2025, 12, 31), ProducerRules.nextAgmDue(LocalDate.of(2024, 10, 10)), "one in each year comes first");
    }

    @Test
    void nomineeIsDueThreeMonthsAfterBecomingAMember() {
        Registry r = Fixtures.withMembers(1);
        Member m = r.admit();
        m.particulars("No nominee", "", Member.Gender.M, Member.Category.INDIVIDUAL, "", "", "", "", Member.IdType.NONE, "", "",
                "", LocalDate.of(2024, 6, 10));
        r.add(m);
        assertTrue(has(Checker.check(r, LocalDate.of(2024, 9, 10)), Finding.Severity.INFO, "M0002 (by 2024-09-10)"));
        List<Finding> late = Checker.check(r, LocalDate.of(2024, 9, 11));
        assertTrue(has(late, Finding.Severity.WARNING, "M0002 (by 2024-09-10)"));
        assertFalse(has(late, Finding.Severity.INFO, "still to nominate"));
    }

    @Test
    void meetingWithoutQuorumBlocks() {
        Registry r = healthy();
        Meeting egm = r.addMeeting(Meeting.Type.EGM, LocalDate.of(2024, 9, 1), "", "");
        r.setAttendance(egm.id(), List.of("M0001", "M0002"));
        assertTrue(has(Checker.check(r, LocalDate.of(2024, 9, 2)), Finding.Severity.BLOCKER, "2 present, quorum is 5"));
    }

    @Test
    void aMeetingNotYetHeldIsNotJudgedOnQuorum() {
        Registry r = healthy();
        r.addMeeting(Meeting.Type.AGM, LocalDate.of(2025, 8, 10), "", "");
        List<Finding> before = Checker.check(r, LocalDate.of(2025, 8, 9));
        assertFalse(has(before, Finding.Severity.BLOCKER, "Annual general meeting of 2025-08-10"));
        assertTrue(has(before, Finding.Severity.INFO, "Annual general meeting of 2025-08-10: not held yet; it will need 5 present (set by your articles"));
        // From the day itself, nobody marked present is a meeting without quorum.
        assertTrue(has(Checker.check(r, LocalDate.of(2025, 8, 10)), Finding.Severity.BLOCKER, "Annual general meeting of 2025-08-10: 0 present"));
    }

    @Test
    void savedQuorumBelowOneFourthIsNamedAndNotUsed() {
        Registry r = healthy(); // 6 members, so one-fourth is 2
        setQuorum(r, 1);
        assertTrue(has(Checker.check(r, LocalDate.of(2024, 9, 2)), Finding.Severity.WARNING, "quorum of 1 saved under Company is below"));
        assertEquals(2, r.quorum(r.meetings().get(0)));
        assertEquals(1, r.company().generalQuorum(), "the saved figure is kept");
        setQuorum(r, 0);
        assertFalse(has(Checker.check(r, LocalDate.of(2024, 9, 2)), Finding.Severity.WARNING, "saved under Company"));
        assertEquals(2, r.quorum(r.meetings().get(0)));
    }

    private static void setQuorum(Registry r, int q) {
        Company c = r.company();
        c.set(c.name(), c.cin(), "", c.incorporated(), c.yearEnd(), c.faceValuePaise(), q, 5, 15, 300,
                c.maxHoldingPercent(), c.smallMarginalMinPercent(), c.marginalBelowHa(), c.smallBelowHa());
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
        assertTrue(has(fs, Finding.Severity.INFO, "still to nominate"));
    }
}
