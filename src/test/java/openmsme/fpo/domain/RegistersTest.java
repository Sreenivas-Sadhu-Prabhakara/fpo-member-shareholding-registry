package openmsme.fpo.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class RegistersTest {

    private static final LocalDate TODAY = LocalDate.of(2025, 2, 1);

    @Test
    void registerOfMembersShowsHoldingNumbersAndCessation() {
        Registry r = Fixtures.withMembers(3);
        r.transfer("M0003", "M0001", LocalDate.of(2025, 1, 5), 10, "", 1000_00, "BM 2", "");
        r.cease("M0003", LocalDate.of(2025, 1, 6), "Resigned");
        Registers.Sheet s = Registers.build("members", r, TODAY);
        assertEquals(3, s.rows().size());
        List<String> first = s.rows().get(0);
        int held = s.headers().indexOf("Shares held");
        assertEquals("20", first.get(held));
        assertEquals("1-10, 21-30", first.get(s.headers().indexOf("Distinctive numbers")));
        assertEquals("2,000.00", first.get(s.headers().indexOf("Amount paid (₹)")));
        assertEquals("Aadhaar xxxx-xxxx-1234", first.get(s.headers().indexOf("KYC")));
        List<String> third = s.rows().get(2);
        assertEquals("0", third.get(held));
        assertEquals("2025-01-06", third.get(s.headers().indexOf("Date of cessation")));
        assertTrue(s.tail().get(0).contains("2 active members, 1 ceased; 30 shares issued"));
    }

    @Test
    void allotmentAndTransferRegistersKeepTheirOwnEntries() {
        Registry r = Fixtures.withMembers(2);
        r.transfer("M0001", "M0002", LocalDate.of(2025, 1, 5), 3, "", 300_00, "BM 2", "sale");
        Registers.Sheet a = Registers.build("allotments", r, TODAY);
        assertEquals(2, a.rows().size());
        assertEquals("Total allotted: 20 shares, ₹2,000.00.", a.tail().get(0));
        Registers.Sheet t = Registers.build("transfers", r, TODAY);
        assertEquals(List.of("3", "2025-01-05", "M0001", "Farmer 1", "M0002", "Farmer 2", "3", "1-3", "300.00", "BM 2", "sale"),
                t.rows().get(0));
    }

    @Test
    void landRegisterClassifiesMembers() {
        Registry r = Fixtures.company();
        Member m = Fixtures.member(r, "Two plots", Member.Gender.F, "0.6");
        m.addLand(LandParcel.of("44/2", "Hosahalli", "2", "acre", "leased"));
        Registers.Sheet s = Registers.build("land", r, TODAY);
        assertEquals(2, s.rows().size());
        assertEquals("0.8094", s.rows().get(1).get(4), "2 acres in hectares");
        assertEquals("1.4094", s.rows().get(1).get(6));
        assertEquals("Small", s.rows().get(1).get(7));
    }

    @Test
    void attendanceAndVotingLists() {
        Registry r = Fixtures.withMembers(5);
        Meeting m = r.addMeeting(Meeting.Type.AGM, LocalDate.of(2024, 9, 20), "School hall", "");
        r.setAttendance(m.id(), List.of("M0001", "M0002", "M0003", "M0004", "M0005"));
        r.addResolution(m.id(), "Adopt accounts", Meeting.Resolution.Kind.ORDINARY);
        r.addResolution(m.id(), "Alter articles", Meeting.Resolution.Kind.SPECIAL);
        r.vote(m.id(), 2, "M0005", Meeting.Vote.AGAINST);
        r.vote(m.id(), 2, "M0004", Meeting.Vote.AGAINST);
        r.voteRest(m.id(), 1, Meeting.Vote.FOR);
        r.voteRest(m.id(), 2, Meeting.Vote.FOR);
        // Printed before anyone is marked, say for signatures on the day: no verdict yet.
        Meeting planned = r.addMeeting(Meeting.Type.AGM, LocalDate.of(2025, 9, 20), "School hall", "");
        assertEquals("Quorum 5 (set by your articles, above one-fourth of 5 members); nobody is marked present yet.",
                Registers.attendance(r, planned).tail().get(0));
        Registers.Sheet att = Registers.attendance(r, m);
        assertEquals(5, att.rows().size());
        assertEquals("Present 5 of 5; quorum 5 (set by your articles, above one-fourth of 5 members) — met.", att.tail().get(0));
        Registers.Sheet v = Registers.voting(r, m);
        assertEquals(List.of("#", "Folio", "Name", "R1", "R2"), v.headers());
        assertEquals(List.of("5", "M0005", "Farmer 5", "for", "against"), v.rows().get(4));
        assertTrue(v.tail().get(0).endsWith("for 5, against 0, abstain 0 — PASSED"));
        assertTrue(v.tail().get(1).endsWith("for 3, against 2, abstain 0 — NOT PASSED"), "3 is not three times 2");
    }

    @Test
    void csvQuotesAndDefusesFormulas() {
        Registers.Sheet s = new Registers.Sheet("x", "X", List.of(), List.of("a", "b"),
                List.of(List.of("=SUM(A1)", "Rao, \"K\"")), List.of());
        assertEquals("a,b\r\n'=SUM(A1),\"Rao, \"\"K\"\"\"\r\n", Registers.csv(s));
    }

    @Test
    void htmlEscapesEverything() {
        Registry r = Fixtures.company();
        Member m = r.admit();
        m.particulars("<script>x</script>", "", Member.Gender.M, Member.Category.INDIVIDUAL, "", "", "", "",
                Member.IdType.NONE, "", "", "", Fixtures.INC);
        r.add(m);
        String html = Registers.html(Registers.build("members", r, TODAY), TODAY);
        assertFalse(html.contains("<script>x"));
        assertTrue(html.contains("&lt;script&gt;x"));
        assertTrue(html.contains("<title>Register of members</title>"));
        assertThrows(IllegalArgumentException.class, () -> Registers.build("nope", r, TODAY));
    }

    @Test
    void textMoneyHelpers() {
        assertEquals("1,23,45,678.05", Text.rupees(12_345_678_05L));
        assertEquals("999.00", Text.rupees(999_00));
        assertEquals("-1,000.50", Text.rupees(-1000_50));
        assertEquals(1_00_000_50L, Text.paise("1,00,000.50"));
        assertEquals(10_00, Text.paise("10"));
        assertEquals(0, Text.paise(" "));
        assertThrows(IllegalArgumentException.class, () -> Text.paise("10.005"));
        assertThrows(IllegalArgumentException.class, () -> Text.paise("ten"));
    }

    @Test
    void memberValidation() {
        Member m = new Member("M0001");
        assertThrows(IllegalArgumentException.class, () -> m.particulars("A", "", null, null, "", "", "", "",
                Member.IdType.AADHAAR_LAST4, "123456789012", "", "", Fixtures.INC), "full Aadhaar refused");
        assertThrows(IllegalArgumentException.class, () -> m.particulars("A", "", null, null, "", "", "12345", "",
                Member.IdType.NONE, "", "", "", Fixtures.INC));
        assertThrows(IllegalArgumentException.class, () -> m.particulars("A", "", null, null, "", "", "", "",
                Member.IdType.NONE, "", "ABC", "", Fixtures.INC));
        assertThrows(IllegalArgumentException.class, () -> m.particulars("A", "", null, null, "", "", "", "",
                Member.IdType.VOTER_ID, " ", "", "", Fixtures.INC));
        m.particulars(" A  B ", "", null, null, "", "", "98450 12345", "", Member.IdType.NONE, "ignored", "abcde1234f", "",
                Fixtures.INC);
        assertEquals("A B", m.name());
        assertEquals("9845012345", m.phone());
        assertEquals("ABCDE1234F", m.pan());
        assertEquals("", m.idRef());
        m.addLand(new LandParcel("12", "V", new BigDecimal("1"), null));
        assertThrows(IllegalArgumentException.class, () -> m.addLand(new LandParcel("12", "v", BigDecimal.ONE, null)));
        assertThrows(IllegalArgumentException.class, () -> new LandParcel("13", "V", BigDecimal.ZERO, null));
    }

    @Test
    void admissionBeforeIncorporationOrAfterFirstEntryIsRefused() {
        Registry r = Fixtures.withMembers(1);
        Member m = r.member("M0001");
        m.particulars(m.name(), "", m.gender(), m.category(), "", "", "", "", Member.IdType.NONE, "", "", "",
                LocalDate.of(2024, 7, 1));
        assertThrows(IllegalArgumentException.class, () -> r.checkMember(m), "allotted on 2024-06-01");
        Member n = r.admit();
        n.particulars("Early", "", null, null, "", "", "", "", Member.IdType.NONE, "", "", "", LocalDate.of(2024, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> r.add(n));
    }

    @Test
    void companyValidation() {
        Company c = new Company();
        assertThrows(IllegalArgumentException.class, () -> c.set("X", "BAD", "", null, null, 10_00, 0, 5, 15, 0,
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TWO));
        assertThrows(IllegalArgumentException.class, () -> c.set("X", "", "", null, null, 10_00, 0, 6, 5, 0,
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TWO));
        assertThrows(IllegalArgumentException.class, () -> c.set("X", "", "", null, null, 10_00, 0, 5, 15, 0,
                new BigDecimal("101"), BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TWO));
        assertThrows(IllegalArgumentException.class, () -> c.set("X", "", "", null, null, 10_00, 0, 5, 15, 0,
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TWO, BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> c.set("X", "", "", null, null, 0, 0, 5, 15, 0,
                BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TWO));
    }
}
