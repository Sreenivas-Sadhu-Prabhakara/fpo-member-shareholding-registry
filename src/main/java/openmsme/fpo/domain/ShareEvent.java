package openmsme.fpo.domain;

import java.time.LocalDate;
import java.util.List;

/**
 * One line of the share ledger: an allotment of new shares to a member, or a
 * transfer of existing shares from one member to another. The distinctive
 * numbers that moved are fixed when the event is recorded, so the registers
 * printed later never renumber.
 */
public record ShareEvent(int number, Kind kind, LocalDate date, String fromFolio, String toFolio, long shares,
        List<ShareRange> ranges, long amountPaise, String authority, String note) {

    public enum Kind { ALLOTMENT, TRANSFER }

    public ShareEvent {
        ranges = List.copyOf(ranges);
        if (ShareRange.total(ranges) != shares) {
            throw new IllegalArgumentException("event " + number + ": distinctive numbers do not add up to " + shares + " shares");
        }
        fromFolio = fromFolio == null ? "" : fromFolio;
        authority = authority == null ? "" : authority;
        note = note == null ? "" : note;
    }
}
