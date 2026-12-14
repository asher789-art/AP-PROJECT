package my.edu.taylors.ap.scenario.mine;

import java.time.LocalDateTime;

// Stores one equipment loan record saved in runtime/loans.json
public record Loan(
        String loanId,
        String memberId,
        String equipmentCode,
        String start,
        String due,
        String returnedAt
) {
    public boolean isActive() {
        return returnedAt == null || returnedAt.isBlank();
    }

    public LocalDateTime getDueDateTime() {
        return LocalDateTime.parse(due);
    }

    public Loan markAsReturned(LocalDateTime returnTime) {
        return new Loan(loanId, memberId, equipmentCode, start, due, returnTime.toString());
    }
}
