package my.edu.taylors.ap.scenario.makerspace;

import java.util.Objects;

public class BorrowingWorkflowService {

    public enum Decision {
        ASK_CLARIFICATION,
        REJECTED,
        NEEDS_CONFIRMATION,
        READY_TO_BORROW
    }

    public record WorkflowResult(
            Decision decision,
            BorrowingRequest parsedRequest,
            LoanDurationService.DurationQuote quote,
            String message
    ) { }

    private final BorrowingRequestExtractor extractor;
    private final LoanDurationService durationService;

    public BorrowingWorkflowService(
            BorrowingRequestExtractor extractor,
            LoanDurationService durationService
    ) {
        this.extractor = Objects.requireNonNull(extractor, "extractor must not be null");
        this.durationService = Objects.requireNonNull(durationService, "durationService must not be null");
    }

    public WorkflowResult handleUserMessage(String memberId, String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return new WorkflowResult(
                    Decision.ASK_CLARIFICATION,
                    null,
                    null,
                    "Please tell me which equipment you want to borrow and for how many hours."
            );
        }

        BorrowingRequest request = extractor.extract(userMessage.trim());
        if (request == null || request.equipmentCode() == null || request.equipmentCode().isBlank()) {
            return new WorkflowResult(
                    Decision.ASK_CLARIFICATION,
                    request,
                    null,
                    "Please specify which equipment item or code you want to borrow."
            );
        }

        try {
            LoanDurationService.DurationQuote quote = durationService.quoteDuration(
                    memberId,
                    request.equipmentCode(),
                    request.category(),
                    request.requestedHours()
            );

            if (!request.confirmRequested()) {
                String prompt = "Please confirm before borrowing: "
                        + quote.equipmentCode()
                        + " for " + quote.approvedHours() + "h "
                        + "(max allowed: " + quote.maxAllowedHours() + "h, due at " + quote.dueTime() + "). "
                        + "Reply to confirm.";
                return new WorkflowResult(Decision.NEEDS_CONFIRMATION, request, quote, prompt);
            }

            return new WorkflowResult(
                    Decision.READY_TO_BORROW,
                    request,
                    quote,
                    "Confirmed: borrowing " + quote.equipmentCode()
                            + " for " + quote.approvedHours() + "h (due at " + quote.dueTime() + ")."
            );
        } catch (LoanDurationException ex) {
            return new WorkflowResult(Decision.REJECTED, request, null, ex.getMessage());
        }
    }
}
