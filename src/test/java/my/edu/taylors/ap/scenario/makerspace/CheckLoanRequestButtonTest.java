// AI-ASSISTED: Kiro, 2026-12-17 (Member 3: tests the "Check loan request" button wiring)
package my.edu.taylors.ap.scenario.makerspace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import my.edu.taylors.ap.config.GroupSeeder;
import my.edu.taylors.ap.data.JsonStore;
import my.edu.taylors.ap.scenario.common.RuleViolationException;
import my.edu.taylors.ap.scenario.common.StructuredResult;
import my.edu.taylors.ap.trace.TraceLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs the real MakerspaceModule.runStructured (the "Check loan request" button) with a fake chat
 * model, so it needs no LLM. Shows Member 3's extractor + workflow are what the button now uses.
 */
class CheckLoanRequestButtonTest {

    static final String QUILLMARK = "generated";

    private static final ZoneId ZONE = ZoneId.of("Asia/Kuala_Lumpur");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 17, 10, 0);

    @TempDir
    Path tempDir;

    /** Fake LLM: always answers with {@link #nextJson} and remembers the prompt it was sent. */
    private String nextJson;
    private String lastPrompt;
    private MakerspaceModule module;

    @BeforeEach
    void setUp() throws Exception {
        ChatModel fakeModel = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                List<ChatMessage> messages = request.messages();
                lastPrompt = messages.get(messages.size() - 1).toString();
                return ChatResponse.builder().aiMessage(AiMessage.from(nextJson)).build();
            }
        };
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        module = new MakerspaceModule(GroupSeeder.profileFor(22), Path.of("scenarios/s2-makerspace/data"),
                tempDir.resolve("runtime"), fakeModel, new TraceLogger(tempDir.resolve("traces"), "TEST"), clock);
    }

    private void aiReturns(String code, String category, Integer hours, boolean confirm) {
        nextJson = "{\"equipmentCode\":" + quote(code) + ",\"category\":" + quote(category)
                + ",\"requestedHours\":" + hours + ",\"confirmRequested\":" + confirm + "}";
    }

    private static String quote(String s) {
        return s == null ? "null" : "\"" + s + "\"";
    }

    @Test
    void validRequestShowsConfirmationAndBorrowsOnlyWhenCommitted() throws Exception {
        aiReturns("EQ-ELE-01", "ELECTRONICS", 24, false);

        StructuredResult result = module.runStructured("MKR-0114", "Borrow the Arduino kit for 24 hours");

        assertTrue(result.committable(), "valid request must offer the Yes/No pop-up");
        assertTrue(result.summary().contains("Rule M2: EQ-ELE-01 (ELECTRONICS) requested 24h, within the 36h limit"));
        assertTrue(result.summary().contains("Confirm to borrow?"));

        // Nothing is borrowed until the user clicks Yes (the UI then runs commit()).
        Path loansFile = tempDir.resolve("runtime/loans.json");
        int before = JsonStore.of(loansFile, Loan.class).findAll().size();
        String done = result.commit().call();
        assertTrue(done.startsWith("Loan LN-"));
        assertEquals(before + 1, JsonStore.of(loansFile, Loan.class).findAll().size());
    }

    @Test
    void printerCodeWithoutCategoryStillGetsEightHourLimit() throws Exception {
        aiReturns("EQ-PRN-01", null, null, false);   // the model did not fill in the category

        StructuredResult result = module.runStructured("MKR-0113", "Borrow EQ-PRN-01");

        assertTrue(result.summary().contains("EQ-PRN-01 (PRINTER3D) allowed 8h"));
        assertTrue(result.summary().contains("due 2026-12-17 18:00"));
    }

    @Test
    void printerOverEightHoursIsRejectedWithRuleM2() {
        aiReturns("EQ-PRN-01", "PRINTER3D", 12, true);

        RuleViolationException ex = assertThrows(RuleViolationException.class,
                () -> module.runStructured("MKR-0113", "Yes confirm EQ-PRN-01 for 12 hours"));

        assertEquals("M2", ex.ruleId());
        assertTrue(ex.getMessage().contains("exceeds allowed maximum of 8h"));
    }

    @Test
    void unclearRequestAsksWhichEquipment() {
        aiReturns(null, null, null, false);

        RuleViolationException ex = assertThrows(RuleViolationException.class,
                () -> module.runStructured("MKR-0113", "Can I borrow something?"));

        assertEquals("FORMAT", ex.ruleId());
        assertTrue(ex.getMessage().contains("which equipment"));
    }

    @Test
    void aiIsGivenTheEquipmentCatalogue() throws Exception {
        aiReturns("EQ-ELE-01", "ELECTRONICS", null, false);

        module.runStructured("MKR-0114", "Can I borrow the Arduino kit?");

        assertTrue(lastPrompt.contains("EQ-ELE-01=Arduino Uno R4 starter kit (ELECTRONICS)"));
    }

    @Test
    void memberTwoSafetyQuizRuleStillApplies() {
        aiReturns("EQ-SOL-01", "SOLDERING", 4, false);   // MKR-0114 has not passed the safety quiz (M1)

        assertThrows(RuleViolationException.class,
                () -> module.runStructured("MKR-0114", "Borrow a soldering station for 4 hours"));
    }
}
