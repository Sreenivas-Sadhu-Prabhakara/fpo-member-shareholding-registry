package openmsme.fpo.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import openmsme.fpo.domain.Director;
import openmsme.fpo.domain.LandParcel;
import openmsme.fpo.domain.Meeting;
import openmsme.fpo.domain.Member;
import openmsme.fpo.domain.Registers;

class StoreTest {

    @TempDir
    Path dir;

    private static final LocalDate D = LocalDate.of(2024, 6, 1);

    private static void member(openmsme.fpo.domain.Registry r, String name) {
        Member m = r.admit();
        m.particulars(name, "Father", Member.Gender.F, Member.Category.INDIVIDUAL, "Main road", "Hosahalli", "9845012345",
                "ragi", Member.IdType.VOTER_ID, "KA/01/123", "ABCDE1234F", "Son", D);
        m.addLand(new LandParcel("7/" + name.length(), "Hosahalli", new BigDecimal("0.75"), LandParcel.Tenure.LEASED));
        r.add(m);
    }

    @Test
    void everythingSurvivesASaveAndReload() throws IOException {
        Path file = dir.resolve("fpo.json");
        Store s = Store.open(file);
        s.update(r -> {
            r.company().set("Kaveri FPC", "", "Mandya", D, MonthDay.of(3, 31), 50_00, 3, 5, 15, 300, BigDecimal.TEN,
                    new BigDecimal("50"), BigDecimal.ONE, BigDecimal.TWO);
            member(r, "Asha");
            member(r, "Basu");
            r.allot("M0001", D, 10, "BR1", "");
            r.allot("M0002", D, 10, "BR1", "");
            r.transfer("M0002", "M0001", D.plusDays(5), 10, "", 500_00, "BM1", "");
            r.cease("M0002", D.plusDays(6), "moved away");
            Director d = r.newDirector();
            d.particulars("01234567", "Asha", "M0001", Director.Kind.ELECTED, "Chair", D);
            r.add(d);
            Meeting m = r.addMeeting(Meeting.Type.AGM, D.plusDays(30), "Hall", "first AGM");
            r.setAttendance(m.id(), List.of("M0001"));
            r.addResolution(m.id(), "Appoint auditor", Meeting.Resolution.Kind.ORDINARY);
            r.vote(m.id(), 1, "M0001", Meeting.Vote.FOR);
        });
        if (!System.getProperty("os.name").toLowerCase().contains("win")) {
            assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        }
        String before = s.read(r -> Registers.csv(Registers.build("members", r, D.plusDays(40))));
        Store again = Store.open(file);
        String after = again.read(r -> Registers.csv(Registers.build("members", r, D.plusDays(40))));
        assertEquals(before, after);
        assertEquals(Json.pretty(s.read(Codec::registry)), Json.pretty(again.read(Codec::registry)));
        assertTrue(again.<Boolean>read(r -> r.meeting(1).resolution(1).passed()));
        assertEquals(21L, again.<Long>read(r -> r.nextDistinctive()));
        assertEquals("M0003", again.read(r -> r.admit().folio()));
    }

    @Test
    void aRefusedChangeIsRolledBack() throws IOException {
        Store s = Store.open(dir.resolve("fpo.json"));
        s.update(r -> member(r, "Asha"));
        assertThrows(IllegalStateException.class, () -> s.update(r -> {
            r.allot("M0001", D, 5, "BR", "");
            r.cease("M0001", D, "x");
        }));
        assertEquals(0, (int) s.<Integer>read(r -> r.events().size()));
        assertFalse(Files.readString(dir.resolve("fpo.json")).contains("ALLOTMENT"));
    }

    @Test
    void aDamagedLedgerIsRefusedOnOpen() throws IOException {
        Path file = dir.resolve("bad.json");
        Files.writeString(file, "{\"format\":1,\"members\":[{\"folio\":\"M0001\",\"name\":\"A\",\"admitted\":\"2024-06-01\"}],"
                + "\"ledger\":[{\"number\":1,\"kind\":\"TRANSFER\",\"date\":\"2024-06-02\",\"from\":\"M0001\",\"to\":\"M0001\","
                + "\"shares\":1,\"numbers\":\"1\",\"amountPaise\":0}]}");
        IOException e = assertThrows(IOException.class, () -> Store.open(file));
        assertTrue(e.getMessage().contains("could not be read"));
        Files.writeString(file, "{\"format\":9}");
        assertThrows(IOException.class, () -> Store.open(file));
        Files.writeString(file, "not json");
        assertThrows(IOException.class, () -> Store.open(file));
    }
}
