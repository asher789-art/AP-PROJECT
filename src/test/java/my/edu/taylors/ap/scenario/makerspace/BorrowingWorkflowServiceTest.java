// AI-ASSISTED: Kiro, 2026-12-16 (Member 3: valid / invalid / unclear request and confirmation tests)
package my.edu.taylors.ap.scenario.makerspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import my.edu.taylors.ap.scenario.makerspace.BorrowingWorkflowService.Decision;
import my.edu.taylors.ap.scenario.makerspace.BorrowingWorkflowService.WorkflowResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the Member 3 borrowing workflow: structured request -> validation -> confirmation.
 * The AI extractor is replaced by a fake that returns a fixed BorrowingRequest for each message,
 * so these tests run without an LLM (also in GitHub Actions).
 */
class BorrowingWorkflowServiceTest {

    static final String QUILLMARK = "generated";

    private static final String EVEN_MEMBER = "MKR-0114";
    private static final String ODD_MEMBER = "MKR-0113";

    /** Fake AI: message text -> structured request it "extracted". Unknown text -> null. */
    private final Map<String, BorrowingRequest> fakeAiAnswers = new HashMap<>();
    private int extractorCalls;
    private BorrowingWorkflowService workflow;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T10:00:00Z"), ZoneOffset.UTC);
        BorrowingRequestExtractor fakeExtractor = text -> {
            extractorCalls++;
            return fakeAiAnswers.get(text);
        };
        workflow = new BorrowingWorkflowService(fakeExtractor, new LoanDurationService(clock, 36));
    }

    // ---------- VALID requests: must ask for confirmation first ----------

    @Test
    void validRequestWithoutConfirmationAsksUserToConfirm() {
        String msg = "I want to borrow EQ-ELE-01 for 24 hours";
        fakeAiAnswers.put(msg, new BorrowingRequest("EQ-ELE-01", "ELECTRONICS", 24, false));

        WorkflowResult result = workflow.handleUserMessage(EVEN_MEMBER, msg);

        assertEquals(Decision.NEEDS_CONFIRMATION, result.decision());
        assertNotNull(result.quote());
        assertEquals(24, result.quote().approvedHours());
        assertEquals(Instant.parse("2026-12-17T10:00:00Z"), result.quote().dueTime());
        assertTrue(result.message().startsWith("Please confirm before borrowing"));
    }

    @Test
    void validRequestWithConfirmationIsReadyToBorrow() {
        String msg = "Yes, confirm EQ-ELE-01 for 24 hours";
        fakeAiAnswers.put(msg, new BorrowingRequest("EQ-ELE-01", "ELECTRONICS", 24, true));

        WorkflowResult result = workflow.handleUserMessage(EVEN_MEMBER, msg);

        assertEquals(Decision.READY_TO_BORROW, result.decision());
        assertEquals(24, result.quote().approvedHours());
        assertTrue(result.message().startsWith("Confirmed: borrowing EQ-ELE-01"));
    }

    @Test
    void confirmationFlowTwoStepsAskThenBorrow() {
        String ask = "Can I borrow the Arduino kit EQ-ELE-01?";
        String confirm = "Yes please, confirm it";
        fakeAiAnswers.put(ask, new BorrowingRequest("EQ-ELE-01", "ELECTRONICS", null, false));
        fakeAiAnswers.put(confirm, new BorrowingRequest("EQ-ELE-01", "ELECTRONICS", null, true));

        WorkflowResult first = workflow.handleUserMessage(ODD_MEMBER, ask);
        WorkflowResult second = workflow.handleUserMessage(ODD_MEMBER, confirm);

        assertEquals(Decision.NEEDS_CONFIRMATION, first.decision());
        assertEquals(Decision.READY_TO_BORROW, second.decision());
        // No hours given: odd member ID gets the full 36 + 12 = 48 hours (rule M2).
        assertEquals(48, second.quote().approvedHours());
    }

    @Test
    void printerRequestWithinEightHoursNeedsConfirmation() {
        String msg = "Book the 3D printer EQ-PRN-01 for 6 hours";
        fakeAiAnswers.put(msg, new BorrowingRequest("EQ-PRN-01", "PRINTER3D", 6, false));

        WorkflowResult result = workflow.handleUserMessage(ODD_MEMBER, msg);

        assertEquals(Decision.NEEDS_CONFIRMATION, result.decision());
        assertEquals(6, result.quote().approvedHours());
        assertEquals(8, result.quote().maxAllowedHours());
    }

    // ---------- INVALID requests: rejected, never reach confirmation ----------

    @Test
    void printerOverEightHoursIsRejectedEvenIfUserConfirms() {
        String msg = "Confirm EQ-PRN-01 for 12 hours";
        fakeAiAnswers.put(msg, new BorrowingRequest("EQ-PRN-01", "PRINTER3D", 12, true));

        WorkflowResult result = workflow.handleUserMessage(ODD_MEMBER, msg);

        assertEquals(Decision.REJECTED, result.decision());
        assertNull(result.quote());
        assertTrue(result.message().contains("exceeds allowed maximum of 8h"));
    }

    @Test
    void evenMemberOver36HoursIsRejected() {
        String msg = "Borrow EQ-ELE-01 for 40 hours";
        fakeAiAnswers.put(msg, new BorrowingRequest("EQ-ELE-01", "ELECTRONICS", 40, false));

        WorkflowResult result = workflow.handleUserMessage(EVEN_MEMBER, msg);

        assertEquals(Decision.REJECTED, result.decision());
        assertTrue(result.message().contains("exceeds allowed maximum of 36h"));
    }

    @Test
    void zeroHoursIsRejected() {
        String msg = "Borrow EQ-ELE-01 for 0 hours";
        fakeAiAnswers.put(msg, new BorrowingRequest("EQ-ELE-01", "ELECTRONICS", 0, false));

        WorkflowResult result = workflow.handleUserMessage(EVEN_MEMBER, msg);

        assertEquals(Decision.REJECTED, result.decision());
        assertTrue(result.message().contains("greater than 0 hours"));
    }

    // ---------- UNCLEAR requests: ask the user what they mean ----------

    @Test
    void requestWithoutEquipmentAsksForClarification() {
        String msg = "Can I borrow something for the weekend?";
        fakeAiAnswers.put(msg, new BorrowingRequest(null, null, null, false));

        WorkflowResult result = workflow.handleUserMessage(EVEN_MEMBER, msg);

        assertEquals(Decision.ASK_CLARIFICATION, result.decision());
        assertNull(result.quote());
        assertTrue(result.message().contains("which equipment"));
    }

    @Test
    void messageTheAiCannotParseAsksForClarification() {
        WorkflowResult result = workflow.handleUserMessage(EVEN_MEMBER, "asdfgh ???");

        assertEquals(Decision.ASK_CLARIFICATION, result.decision());
        assertNull(result.parsedRequest());
    }

    @Test
    void blankMessageAsksForClarificationWithoutCallingTheAi() {
        WorkflowResult result = workflow.handleUserMessage(EVEN_MEMBER, "   ");

        assertEquals(Decision.ASK_CLARIFICATION, result.decision());
        assertEquals(0, extractorCalls);
        assertFalse(result.message().isBlank());
    }
}
