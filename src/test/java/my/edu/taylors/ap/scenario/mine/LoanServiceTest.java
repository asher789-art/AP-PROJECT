package my.edu.taylors.ap.scenario.mine;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// Unit tests for borrowing, Loan ID generation, returns, and Rule M4 boundaries
class LoanServiceTest {

    // Simple in-memory repository used only for testing without files
    private static class FakeLoanRepository implements LoanRepository {
        private List<Loan> savedLoans;

        FakeLoanRepository(List<Loan> initialLoans) {
            this.savedLoans = new ArrayList<>(initialLoans);
        }

        @Override
        public List<Loan> loadAll() {
            return new ArrayList<>(savedLoans);
        }

        @Override
        public void saveAll(List<Loan> loans) {
            this.savedLoans = new ArrayList<>(loans);
        }
    }

    private Clock fixedClock(String timeText) {
        return Clock.fixed(Instant.parse(timeText), ZoneOffset.UTC);
    }

    @Test
    void testRecordLoanAndGenerateId() {
        List<Loan> starter = List.of(
                new Loan("LN-0008", "MKR-0115", "EQ-ELE-01", "2026-10-18T10:00", "2026-10-20T10:00", null)
        );
        FakeLoanRepository repo = new FakeLoanRepository(starter);
        LoanService service = new LoanService(repo, fixedClock("2026-10-20T12:00:00Z"));

        Loan created = service.recordLoan("MKR-0115", "EQ-TOO-01", 48);

        assertEquals("LN-0009", created.loanId());
        assertEquals("MKR-0115", created.memberId());
        assertEquals("EQ-TOO-01", created.equipmentCode());
        assertEquals("2026-10-20T12:00", created.start());
        assertEquals("2026-10-22T12:00", created.due());
        assertTrue(created.isActive());
        assertEquals(2, repo.loadAll().size());
    }

    @Test
    void testRuleM4LateFeeBoundaries() {
        LoanService service = new LoanService(new FakeLoanRepository(List.of()), fixedClock("2026-10-20T00:00:00Z"));
        LocalDateTime due = LocalDateTime.of(2026, 10, 20, 10, 0, 0);

        // On time or early -> 0 sen
        assertEquals(0, service.calculateLateFeeSen(due, due.minusMinutes(10)));
        assertEquals(0, service.calculateLateFeeSen(due, due));

        // 1 second or 1 minute late -> 1 started hour -> 55 sen
        assertEquals(55, service.calculateLateFeeSen(due, due.plusSeconds(1)));
        assertEquals(55, service.calculateLateFeeSen(due, due.plusMinutes(1)));

        // Exactly 60 minutes late -> still 1 started hour -> 55 sen
        assertEquals(55, service.calculateLateFeeSen(due, due.plusMinutes(60)));

        // 60 minutes + 1 second -> 2 started hours -> 110 sen
        assertEquals(110, service.calculateLateFeeSen(due, due.plusMinutes(60).plusSeconds(1)));

        // 54 started hours -> 2970 sen (RM29.70)
        assertEquals(2970, service.calculateLateFeeSen(due, due.plusHours(54)));

        // 55+ started hours -> capped at 3000 sen (RM30.00)
        assertEquals(3000, service.calculateLateFeeSen(due, due.plusHours(54).plusSeconds(1)));
        assertEquals(3000, service.calculateLateFeeSen(due, due.plusHours(100)));
    }

    @Test
    void testReturnLoanAndBlockDoubleReturn() throws Exception {
        Loan activeLoan = new Loan("LN-0001", "MKR-0115", "EQ-ELE-01", "2026-10-18T10:00", "2026-10-19T22:00", null);
        FakeLoanRepository repo = new FakeLoanRepository(List.of(activeLoan));
        LoanService service = new LoanService(repo, fixedClock("2026-10-19T23:01:00Z"));

        LoanService.ReturnReceipt receipt = service.returnLoan("MKR-0115", "LN-0001");

        assertEquals(2, receipt.hoursLate());
        assertEquals(110, receipt.lateFeeSen());
        assertEquals("RM1.10", receipt.getFormattedFee());
        assertFalse(repo.loadAll().get(0).isActive());

        assertThrows(LoanExceptions.LoanAlreadyReturnedException.class,
                () -> service.returnLoan("MKR-0115", "LN-0001"));
    }

    @Test
    void testReturnLoanBlocksOtherMember() {
        Loan activeLoan = new Loan("LN-0001", "MKR-0115", "EQ-ELE-01", "2026-10-18T10:00", "2026-10-19T22:00", null);
        LoanService service = new LoanService(new FakeLoanRepository(List.of(activeLoan)), fixedClock("2026-10-19T23:00:00Z"));

        assertThrows(LoanExceptions.UnauthorizedLoanAccessException.class,
                () -> service.returnLoan("MKR-0999", "LN-0001"));
    }
}
