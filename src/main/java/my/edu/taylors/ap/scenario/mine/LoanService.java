package my.edu.taylors.ap.scenario.mine;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

// Member 4 (Group 22): handles borrowing, Loan ID generation, returns, and Rule M4 late fees
public class LoanService {

    // Rule M4: RM0.55 (55 sen) per started hour late, max RM30.00 (3000 sen)
    public static final int FEE_PER_HOUR_SEN = 55;
    public static final int MAX_FEE_SEN = 3000;

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final LoanRepository repository;
    private final Clock clock;

    public LoanService(LoanRepository repository, Clock clock) {
        if (repository == null || clock == null) {
            throw new IllegalArgumentException("Repository and clock cannot be null.");
        }
        this.repository = repository;
        this.clock = clock;
    }

    public record ReturnReceipt(Loan loan, long hoursLate, int lateFeeSen) {
        public String getFormattedFee() {
            return formatSen(lateFeeSen);
        }
    }

    public Loan recordLoan(String memberId, String equipmentCode, int durationHours) {
        if (memberId == null || memberId.isBlank()) {
            throw new IllegalArgumentException("Member ID cannot be empty.");
        }
        if (equipmentCode == null || equipmentCode.isBlank()) {
            throw new IllegalArgumentException("Equipment code cannot be empty.");
        }
        if (durationHours <= 0) {
            throw new IllegalArgumentException("Loan duration must be greater than 0.");
        }

        List<Loan> allLoans = new ArrayList<>(repository.loadAll());
        String newLoanId = generateNextLoanId(allLoans);

        LocalDateTime startTime = LocalDateTime.now(clock);
        LocalDateTime dueTime = startTime.plusHours(durationHours);

        Loan newLoan = new Loan(
                newLoanId,
                memberId.trim(),
                equipmentCode.trim(),
                startTime.format(TIME_FORMAT),
                dueTime.format(TIME_FORMAT),
                null
        );

        allLoans.add(newLoan);
        repository.saveAll(allLoans);
        return newLoan;
    }

    public ReturnReceipt returnLoan(String memberId, String loanId)
            throws LoanExceptions.LoanNotFoundException,
                   LoanExceptions.LoanAlreadyReturnedException,
                   LoanExceptions.UnauthorizedLoanAccessException {

        if (memberId == null || memberId.isBlank() || loanId == null || loanId.isBlank()) {
            throw new IllegalArgumentException("Member ID and loan ID cannot be empty.");
        }

        List<Loan> allLoans = new ArrayList<>(repository.loadAll());
        int index = findLoanIndex(allLoans, loanId.trim());
        if (index == -1) {
            throw new LoanExceptions.LoanNotFoundException(loanId);
        }

        Loan existingLoan = allLoans.get(index);
        if (!existingLoan.memberId().equalsIgnoreCase(memberId.trim())) {
            throw new LoanExceptions.UnauthorizedLoanAccessException(loanId);
        }
        if (!existingLoan.isActive()) {
            throw new LoanExceptions.LoanAlreadyReturnedException(loanId);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        long hoursLate = calculateStartedHoursLate(existingLoan.getDueDateTime(), now);
        int lateFeeSen = calculateLateFeeSen(existingLoan.getDueDateTime(), now);

        Loan updatedLoan = existingLoan.markAsReturned(now);
        allLoans.set(index, updatedLoan);
        repository.saveAll(allLoans);

        return new ReturnReceipt(updatedLoan, hoursLate, lateFeeSen);
    }

    public ReturnReceipt checkLateFee(String memberId, String loanId)
            throws LoanExceptions.LoanNotFoundException,
                   LoanExceptions.UnauthorizedLoanAccessException {

        if (memberId == null || memberId.isBlank() || loanId == null || loanId.isBlank()) {
            throw new IllegalArgumentException("Member ID and loan ID cannot be empty.");
        }

        List<Loan> allLoans = repository.loadAll();
        int index = findLoanIndex(allLoans, loanId.trim());
        if (index == -1) {
            throw new LoanExceptions.LoanNotFoundException(loanId);
        }

        Loan loan = allLoans.get(index);
        if (!loan.memberId().equalsIgnoreCase(memberId.trim())) {
            throw new LoanExceptions.UnauthorizedLoanAccessException(loanId);
        }

        LocalDateTime compareTime;
        if (loan.isActive()) {
            compareTime = LocalDateTime.now(clock);
        } else {
            compareTime = LocalDateTime.parse(loan.returnedAt());
        }

        long hoursLate = calculateStartedHoursLate(loan.getDueDateTime(), compareTime);
        int lateFeeSen = calculateLateFeeSen(loan.getDueDateTime(), compareTime);
        return new ReturnReceipt(loan, hoursLate, lateFeeSen);
    }

    // Counts every started hour past the due time (e.g. 61 minutes late = 2 started hours)
    public long calculateStartedHoursLate(LocalDateTime dueTime, LocalDateTime returnTime) {
        if (!returnTime.isAfter(dueTime)) {
            return 0;
        }
        long totalSecondsLate = Duration.between(dueTime, returnTime).getSeconds();
        long startedHours = totalSecondsLate / 3600;
        if (totalSecondsLate % 3600 > 0) {
            startedHours = startedHours + 1;
        }
        return startedHours;
    }

    // Rule M4: 55 sen per started hour late, capped at 3000 sen (RM30.00)
    public int calculateLateFeeSen(LocalDateTime dueTime, LocalDateTime returnTime) {
        long startedHours = calculateStartedHoursLate(dueTime, returnTime);
        if (startedHours <= 0) {
            return 0;
        }
        // 55 hours * 55 sen = 3025 sen, so 55 or more hours always hits the RM30.00 cap
        if (startedHours >= 55) {
            return MAX_FEE_SEN;
        }
        int totalFeeSen = (int) (startedHours * FEE_PER_HOUR_SEN);
        if (totalFeeSen > MAX_FEE_SEN) {
            return MAX_FEE_SEN;
        }
        return totalFeeSen;
    }

    public static String formatSen(int sen) {
        int ringgit = sen / 100;
        int remainingSen = sen % 100;
        return String.format("RM%d.%02d", ringgit, remainingSen);
    }

    // Finds the highest existing LN-xxxx number and returns the next one
    private String generateNextLoanId(List<Loan> existingLoans) {
        int highestNumber = 0;
        for (int i = 0; i < existingLoans.size(); i++) {
            String id = existingLoans.get(i).loanId();
            if (id != null && id.startsWith("LN-")) {
                String numberPart = id.substring(3);
                try {
                    int number = Integer.parseInt(numberPart);
                    if (number > highestNumber) {
                        highestNumber = number;
                    }
                } catch (NumberFormatException ignored) {
                    // Skip any ID that does not end with digits
                }
            }
        }
        return String.format("LN-%04d", highestNumber + 1);
    }

    private int findLoanIndex(List<Loan> loans, String loanId) {
        for (int i = 0; i < loans.size(); i++) {
            if (loans.get(i).loanId().equalsIgnoreCase(loanId)) {
                return i;
            }
        }
        return -1;
    }
}
