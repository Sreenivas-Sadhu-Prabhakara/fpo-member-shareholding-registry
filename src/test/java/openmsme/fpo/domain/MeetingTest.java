package openmsme.fpo.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class MeetingTest {

    private static final LocalDate AGM = LocalDate.of(2025, 9, 20);

    @Test
    void ordinaryResolutionNeedsMoreForThanAgainst() {
        Meeting.Resolution r = new Meeting.Resolution(1, "Adopt accounts", Meeting.Resolution.Kind.ORDINARY);
        r.vote("A", Meeting.Vote.FOR);
        r.vote("B", Meeting.Vote.AGAINST);
        assertFalse(r.passed(), "a tie fails");
        r.vote("C", Meeting.Vote.FOR);
        assertTrue(r.passed());
    }

    @Test
    void specialResolutionNeedsThreeTimesAsManyFor() {
        Meeting.Resolution r = new Meeting.Resolution(1, "Alter articles", Meeting.Resolution.Kind.SPECIAL);
        r.vote("A", Meeting.Vote.FOR);
        r.vote("B", Meeting.Vote.FOR);
        r.vote("C", Meeting.Vote.AGAINST);
        r.vote("D", Meeting.Vote.ABSTAIN);
        assertFalse(r.passed(), "2 for, 1 against");
        r.vote("D", Meeting.Vote.FOR);
        assertTrue(r.passed(), "3 for, 1 against is exactly three times");
        assertEquals(0, r.count(Meeting.Vote.ABSTAIN));
        assertFalse(new Meeting.Resolution(2, "x", Meeting.Resolution.Kind.SPECIAL).passed(), "no votes, not passed");
    }

    @Test
    void onlyMembersHoldingSharesOnTheDayMayAttend() {
        Registry r = Fixtures.withMembers(3);
        Member late = Fixtures.member(r, "Late joiner", Member.Gender.M, null);
        assertEquals(4, r.members().size());
        Meeting m = r.addMeeting(Meeting.Type.AGM, AGM, "Panchayat hall", "");
        assertEquals(List.of("M0001", "M0002", "M0003"), r.entitled(m), late.folio() + " holds no shares");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> r.setAttendance(m.id(), List.of("M0001", "M0004")));
        assertTrue(e.getMessage().contains("M0004"));
        r.setAttendance(m.id(), List.of("m0001", "M0002", "M0002", ""));
        assertEquals(List.of("M0001", "M0002"), m.presentInOrder());
    }

    @Test
    void votesComeOnlyFromThosePresentAndDropWithAttendance() {
        Registry r = Fixtures.withMembers(4);
        Meeting m = r.addMeeting(Meeting.Type.AGM, AGM, "", "");
        r.setAttendance(m.id(), List.of("M0001", "M0002", "M0003"));
        r.addResolution(m.id(), "Adopt accounts", Meeting.Resolution.Kind.ORDINARY);
        assertThrows(IllegalArgumentException.class, () -> r.vote(m.id(), 1, "M0004", Meeting.Vote.FOR));
        r.vote(m.id(), 1, "M0003", Meeting.Vote.AGAINST);
        r.voteRest(m.id(), 1, Meeting.Vote.FOR);
        Meeting.Resolution res = m.resolution(1);
        assertEquals(2, res.count(Meeting.Vote.FOR));
        assertEquals(1, res.count(Meeting.Vote.AGAINST));
        r.setAttendance(m.id(), List.of("M0001", "M0002"));
        assertEquals(0, res.count(Meeting.Vote.AGAINST), "M0003's vote leaves with their attendance");
        r.vote(m.id(), 1, "M0001", null);
        assertEquals(1, res.count(Meeting.Vote.FOR));
    }

    @Test
    void boardCannotPassSpecialResolutions() {
        Registry r = Fixtures.withMembers(2);
        Meeting b = r.addMeeting(Meeting.Type.BOARD, AGM, "", "");
        assertThrows(IllegalArgumentException.class, () -> r.addResolution(b.id(), "x", Meeting.Resolution.Kind.SPECIAL));
    }

    @Test
    void boardQuorumIsOneThirdAndAtLeastThree() {
        Registry r = Fixtures.withMembers(7);
        Meeting b = r.addMeeting(Meeting.Type.BOARD, AGM, "", "");
        assertEquals(3, r.quorum(b), "no directors yet: three");
        for (int i = 1; i <= 5; i++) {
            Fixtures.director(r, String.format("M%04d", i), "0000000" + i);
        }
        assertEquals(3, r.quorum(b), "5 directors: at least three");
        Fixtures.director(r, "M0006", "00000006");
        Fixtures.director(r, "M0007", "00000007");
        assertEquals(3, r.quorum(b), "7 directors: one third rounds up to 3");
        assertEquals(5, r.quorum(r.addMeeting(Meeting.Type.AGM, AGM, "", "")), "general quorum from the articles");
        assertEquals(3, ProducerRules.boardQuorum(9));
        assertEquals(4, ProducerRules.boardQuorum(10));
        assertEquals(4, ProducerRules.boardQuorum(12));
        assertEquals(5, ProducerRules.boardQuorum(13));
    }

    @Test
    void generalQuorumIsOneFourthOfAllMembersUnlessTheArticlesAskForMore() {
        assertEquals(75, ProducerRules.generalQuorum(300, 30), "a lower number in the articles does not count");
        assertEquals(76, ProducerRules.generalQuorum(301, 0));
        assertEquals(100, ProducerRules.generalQuorum(300, 100));
        Registry r = Fixtures.withMembers(20);
        r.add(memberWithoutShares(r));
        assertEquals(6, r.quorum(r.addMeeting(Meeting.Type.AGM, AGM, "", "")), "21 members, one without shares");
    }

    private static Member memberWithoutShares(Registry r) {
        Member m = r.admit();
        m.particulars("No shares", "", Member.Gender.M, Member.Category.INDIVIDUAL, "", "", "", "", Member.IdType.NONE, "", "",
                "", Fixtures.INC);
        return m;
    }

    @Test
    void boardAttendanceIsDirectorsInOffice() {
        Registry r = Fixtures.withMembers(3);
        Fixtures.director(r, "M0001", "00000001");
        Fixtures.director(r, "M0002", "00000002");
        r.director(2).leave(AGM.minusDays(1), "resigned");
        Meeting b = r.addMeeting(Meeting.Type.BOARD, AGM, "", "");
        assertEquals(List.of("1"), r.entitled(b));
        assertThrows(IllegalArgumentException.class, () -> r.setAttendance(b.id(), List.of("2")));
    }
}
