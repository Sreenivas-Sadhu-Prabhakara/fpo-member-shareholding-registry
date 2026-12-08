package openmsme.fpo.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class LedgerTest {

    private static final LocalDate D = LocalDate.of(2025, 1, 10);

    @Test
    void allotmentsTakeConsecutiveDistinctiveNumbersAndFaceValue() {
        Registry r = Fixtures.withMembers(3);
        ShareEvent e = r.allot("M0002", D, 5, "BR-7", "");
        assertEquals(List.of(new ShareRange(31, 35)), e.ranges());
        assertEquals(500_00, e.amountPaise());
        Ledger l = r.ledger();
        assertEquals(15, l.shares("M0002"));
        assertEquals("11-20, 31-35", ShareRange.join(l.ranges("M0002")));
        assertEquals(35, l.issued());
        assertEquals(3500_00, l.paidUpPaise());
    }

    @Test
    void adjacentAllotmentsToOneMemberMerge() {
        Registry r = Fixtures.withMembers(1);
        r.allot("M0001", D, 5, "BR-2", "");
        assertEquals("1-15", ShareRange.join(r.ledger().ranges("M0001")));
    }

    @Test
    void transferMovesTheLowestNumbersByDefault() {
        Registry r = Fixtures.withMembers(2);
        r.allot("M0001", D, 5, "BR-2", "");   // M0001 holds 1-10 and 21-25
        ShareEvent t = r.transfer("M0001", "M0002", D.plusDays(1), 12, "", 1200_00, "BM 3/2025", "");
        assertEquals(List.of(new ShareRange(1, 10), new ShareRange(21, 22)), t.ranges());
        Ledger l = r.ledger();
        assertEquals("23-25", ShareRange.join(l.ranges("M0001")));
        assertEquals("1-22", ShareRange.join(l.ranges("M0002")));
        assertEquals(25, l.issued());
    }

    @Test
    void transferOfNamedNumbersSplitsTheBlock() {
        Registry r = Fixtures.withMembers(2);
        r.transfer("M0001", "M0002", D, 0, "4-6", 0, "BM 1", "");
        Ledger l = r.ledger();
        assertEquals("1-3, 7-10", ShareRange.join(l.ranges("M0001")));
        assertEquals("4-6, 11-20", ShareRange.join(l.ranges("M0002")));
    }

    @Test
    void transferRefusals() {
        Registry r = Fixtures.withMembers(2);
        assertThrows(IllegalArgumentException.class, () -> r.transfer("M0001", "M0002", D, 1, "", 0, " ", ""),
                "board approval is required");
        assertThrows(IllegalStateException.class, () -> r.transfer("M0001", "M0002", D, 11, "", 0, "BM", ""));
        assertThrows(IllegalStateException.class, () -> r.transfer("M0001", "M0002", D, 0, "15", 0, "BM", ""),
                "share 15 belongs to M0002");
        assertThrows(IllegalArgumentException.class, () -> r.transfer("M0001", "M0002", D, 5, "1-3", 0, "BM", ""));
        assertThrows(IllegalArgumentException.class, () -> r.transfer("M0001", "M0002", D, 0, "1-3, 2-4", 0, "BM", ""));
        assertThrows(IllegalArgumentException.class, () -> r.transfer("M0001", "M0001", D, 1, "", 0, "BM", ""));
        assertThrows(IllegalArgumentException.class, () -> r.transfer("M0009", "M0001", D, 1, "", 0, "BM", ""));
        assertEquals(2, r.events().size(), "nothing was recorded");
    }

    @Test
    void sharesPassOnlyToAnActiveMember() {
        Registry r = Fixtures.withMembers(3);
        r.transfer("M0003", "M0001", D, 10, "", 0, "BM", "");
        r.cease("M0003", D.plusDays(1), "died; shares to M0001");
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> r.transfer("M0001", "M0003", D.plusDays(2), 1, "", 0, "BM", ""));
        assertTrue(e.getMessage().contains("not an active member"));
        assertThrows(IllegalStateException.class, () -> r.allot("M0003", D.plusDays(2), 1, "BR", ""));
    }

    @Test
    void ledgerIsChronological() {
        Registry r = Fixtures.withMembers(2);
        r.allot("M0001", D, 1, "BR", "");
        assertThrows(IllegalArgumentException.class, () -> r.allot("M0001", D.minusDays(1), 1, "BR", ""));
    }

    @Test
    void cessationNeedsAnEmptyFolio() {
        Registry r = Fixtures.withMembers(2);
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> r.cease("M0001", D, "resigned"));
        assertTrue(e.getMessage().contains("still holds 10 shares"));
        r.transfer("M0001", "M0002", D, 10, "", 0, "BM", "");
        assertThrows(IllegalArgumentException.class, () -> r.cease("M0001", D, " "), "reason is required");
        r.cease("M0001", D, "resigned");
        assertThrows(IllegalStateException.class, () -> r.cease("M0001", D, "again"));
        assertTrue(r.member("M0001").isCeased());
    }

    @Test
    void directorMustLeaveBoardBeforeCeasingAsMember() {
        Registry r = Fixtures.withMembers(2);
        Fixtures.director(r, "M0001", "01234567");
        r.transfer("M0001", "M0002", D, 10, "", 0, "BM", "");
        assertThrows(IllegalStateException.class, () -> r.cease("M0001", D, "resigned"));
        r.director(1).leave(D, "ceased to be a member");
        r.cease("M0001", D, "resigned");
    }

    @Test
    void undoRemovesOnlyTheLastEntryAndFreesItsNumbers() {
        Registry r = Fixtures.withMembers(2);
        r.allot("M0001", D, 5, "BR", "");
        assertEquals(26, r.nextDistinctive());
        r.undoLastEvent();
        assertEquals(21, r.nextDistinctive());
        assertEquals(2, r.events().size());
    }

    @Test
    void replayToADateIgnoresLaterEntries() {
        Registry r = Fixtures.withMembers(2);
        r.transfer("M0001", "M0002", D, 4, "", 0, "BM", "");
        Ledger before = Ledger.replay(r.events(), D.minusDays(1));
        assertEquals(10, before.shares("M0001"));
        assertEquals(6, r.ledger().shares("M0001"));
    }

    @Test
    void rangesParseAndPrint() {
        assertEquals(List.of(new ShareRange(1, 10), new ShareRange(15, 15)), ShareRange.parse("1-10, 15"));
        assertThrows(IllegalArgumentException.class, () -> ShareRange.parse("10-1"));
        assertThrows(IllegalArgumentException.class, () -> ShareRange.parse("a-b"));
    }
}
