// AI-ASSISTED: Kiro, 2026-12-16 (Member 3: base hours read from group rule B)
package my.edu.taylors.ap.scenario.makerspace;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LoanDurationService {

    public static final int DEFAULT_BASE_HOURS = 36;
    public static final int ODD_MEMBER_BONUS_HOURS = 12;
    public static final int PRINTER_3D_MAX_HOURS = 8;

    private static final Pattern TRAILING_DIGITS = Pattern.compile("(\\d+)\\s*$");

    private final Clock clock;
    private final int baseHours;

    public LoanDurationService(Clock clock) {
        this(clock, DEFAULT_BASE_HOURS);
    }

    /** Uses the group's configured M2 base period B instead of the 36-hour default. */
    public LoanDurationService(Clock clock, MakerspaceRules rules) {
        this(clock, Objects.requireNonNull(rules, "rules must not be null").baseLoanHours());
    }

    public LoanDurationService(Clock clock, int baseHours) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        if (baseHours <= 0) {
            throw new IllegalArgumentException("baseHours must be positive");
        }
        this.baseHours = baseHours;
    }

    public int allowedHours(String memberId, String category) {
        String normalizedCategory = normalizeCategory(category);
        if ("PRINTER3D".equals(normalizedCategory)) {
            return PRINTER_3D_MAX_HOURS;
        }
        int hours = baseHours;
        if (hasOddNumericMemberId(memberId)) {
            hours += ODD_MEMBER_BONUS_HOURS;
        }
        return hours;
    }

    public DurationQuote quoteDuration(
            String memberId,
            String equipmentCode,
            String category,
            Integer requestedHours
    ) throws LoanDurationException {
        if (equipmentCode == null || equipmentCode.isBlank()) {
            throw new LoanDurationException("Equipment code is required to calculate loan duration.");
        }
        String normalizedCategory = normalizeCategory(category);
        int maxAllowed = allowedHours(memberId, normalizedCategory);
        int effectiveHours = (requestedHours == null) ? maxAllowed : requestedHours;

        if (effectiveHours <= 0) {
            throw new LoanDurationException("Requested loan duration must be greater than 0 hours.");
        }
        if (effectiveHours > maxAllowed) {
            throw new LoanDurationException(
                    "Requested " + effectiveHours + "h for " + equipmentCode.trim()
                            + " (" + normalizedCategory + ") exceeds allowed maximum of "
                            + maxAllowed + "h for member " + memberId + "."
            );
        }

        Instant start = Instant.now(clock);
        Instant due = start.plus(Duration.ofHours(effectiveHours));
        return new DurationQuote(
                memberId,
                equipmentCode.trim().toUpperCase(Locale.ROOT),
                normalizedCategory,
                effectiveHours,
                maxAllowed,
                start,
                due
        );
    }

    public ValidationOutcome validateRequest(String memberId, BorrowingRequest request) {
        if (request == null) {
            return ValidationOutcome.unclear("Could not parse a borrowing request. Please specify the equipment code.");
        }
        if (request.equipmentCode() == null || request.equipmentCode().isBlank()) {
            return ValidationOutcome.unclear("Please specify which equipment item or code you want to borrow.");
        }
        try {
            DurationQuote quote = quoteDuration(
                    memberId,
                    request.equipmentCode(),
                    request.category(),
                    request.requestedHours()
            );
            return ValidationOutcome.valid(quote, request.confirmRequested());
        } catch (LoanDurationException ex) {
            return ValidationOutcome.invalid(ex.getMessage());
        }
    }

    public static boolean hasOddNumericMemberId(String memberId) {
        if (memberId == null || memberId.isBlank()) {
            return false;
        }
        Matcher matcher = TRAILING_DIGITS.matcher(memberId.trim());
        if (!matcher.find()) {
            return false;
        }
        String digits = matcher.group(1);
        char lastDigit = digits.charAt(digits.length() - 1);
        return ((lastDigit - '0') % 2) == 1;
    }

    private static String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            return "STANDARD";
        }
        String upper = category.trim().toUpperCase(Locale.ROOT);
        if (upper.contains("3D") || upper.contains("PRINTER")) {
            return "PRINTER3D";
        }
        return upper;
    }

    public record DurationQuote(
            String memberId,
            String equipmentCode,
            String category,
            int approvedHours,
            int maxAllowedHours,
            Instant startTime,
            Instant dueTime
    ) { }

    public enum Status {
        VALID,
        INVALID,
        UNCLEAR
    }

    public record ValidationOutcome(
            Status status,
            DurationQuote quote,
            boolean confirmedByUser,
            String message
    ) {
        public static ValidationOutcome valid(DurationQuote quote, boolean confirmedByUser) {
            String msg = confirmedByUser
                    ? "Request valid (" + quote.approvedHours() + "h, due " + quote.dueTime() + ") and marked for confirmation."
                    : "Request valid (" + quote.approvedHours() + "h, due " + quote.dueTime() + "). Please confirm before borrowing.";
            return new ValidationOutcome(Status.VALID, quote, confirmedByUser, msg);
        }

        public static ValidationOutcome invalid(String reason) {
            return new ValidationOutcome(Status.INVALID, null, false, reason);
        }

        public static ValidationOutcome unclear(String prompt) {
            return new ValidationOutcome(Status.UNCLEAR, null, false, prompt);
        }
    }
}
