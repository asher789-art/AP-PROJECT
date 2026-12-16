package my.edu.taylors.ap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import my.edu.taylors.ap.scenario.makerspace.LoanDurationException;
import my.edu.taylors.ap.scenario.makerspace.LoanDurationService;
import my.edu.taylors.ap.scenario.makerspace.LoanDurationService.DurationQuote;

class LoanDurationServiceTest {

    private Clock fixedClock;
    private LoanDurationService service;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneOffset.UTC);
        service = new LoanDurationService(fixedClock, 36);
    }

    @Test
    void evenMemberIdGetsBase36HoursForStandardEquipment() throws Exception {
        DurationQuote quote =
                service.quoteDuration("MKR-0112", "EQ-ELE-01", "ELECTRONICS", null);

        assertEquals(36, quote.approvedHours());
        assertEquals(36, quote.maxAllowedHours());
        assertEquals(Instant.parse("2026-11-30T22:00:00Z"), quote.dueTime());
    }

    @Test
    void oddMemberIdGets48HoursForStandardEquipment() throws Exception {
        assertTrue(LoanDurationService.hasOddNumericMemberId("MKR-0113"));

        DurationQuote quote =
                service.quoteDuration("MKR-0113", "EQ-ELE-02", "ELECTRONICS", null);

        assertEquals(48, quote.approvedHours());
        assertEquals(48, quote.maxAllowedHours());
        assertEquals(Instant.parse("2026-12-01T10:00:00Z"), quote.dueTime());
    }

    @Test
    void printer3dIsCappedAt8HoursEvenForOddMemberId() throws Exception {
        DurationQuote quote =
                service.quoteDuration("MKR-0113", "EQ-PRN-01", "PRINTER3D", null);

        assertEquals(8, quote.approvedHours());
        assertEquals(8, quote.maxAllowedHours());
        assertEquals(Instant.parse("2026-11-29T18:00:00Z"), quote.dueTime());
    }

    @Test
    void requestingMoreThanAllowedHoursThrowsLoanDurationException() {
        assertThrows(
                LoanDurationException.class,
                () -> service.quoteDuration("MKR-0112", "EQ-ELE-01", "ELECTRONICS", 37)
        );
        assertThrows(
                LoanDurationException.class,
                () -> service.quoteDuration("MKR-0113", "EQ-PRN-01", "PRINTER3D", 9)
        );
    }

    @Test
    void exactBoundaryHoursSucceed() throws Exception {
        DurationQuote oddExact =
                service.quoteDuration("MKR-0113", "EQ-ELE-01", "ELECTRONICS", 48);
        DurationQuote printerExact =
                service.quoteDuration("MKR-0113", "EQ-PRN-01", "PRINTER3D", 8);

        assertEquals(48, oddExact.approvedHours());
        assertEquals(8, printerExact.approvedHours());
    }
}
