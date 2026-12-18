// AI-ASSISTED: Kiro, 2026-12-17 (Member 3: "Check loan request" button uses BorrowingWorkflowService)
// AI-ASSISTED: Kiro, 2026-12-16 (Member 3: registers LoanDurationTools)
// AI-ASSISTED: ChatGPT, 2026-11-28
// AI-ASSISTED: Claude (Claude Code), 2026-11-28 (Member 2: registers EligibilityTools)
package my.edu.taylors.ap.scenario.makerspace;

import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import my.edu.taylors.ap.config.GroupProfile;
import my.edu.taylors.ap.config.Scenario;
import my.edu.taylors.ap.data.DataAccessException;
import my.edu.taylors.ap.data.JsonStore;
import my.edu.taylors.ap.guardrail.ScopeInputGuardrail;
import my.edu.taylors.ap.scenario.common.RuleViolationException;
import my.edu.taylors.ap.scenario.common.ScenarioModule;
import my.edu.taylors.ap.scenario.common.StructuredResult;
import my.edu.taylors.ap.trace.TraceLogger;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Scenario 2 wiring. Live loans are kept in runtime/loans.json, seeded from data/loans.json on first run. */
public class MakerspaceModule implements ScenarioModule {

    private final MakerspaceService service;
    private final MakerspaceTools tools;
    private final EligibilityTools eligibilityTools;   // Member 2: M1/M3 eligibility AI tools
    private final LoanDurationTools loanDurationTools; // Member 3: M2 loan-duration AI tool
    private final BorrowingWorkflowService borrowingWorkflow; // Member 3: structured request + confirmation

    private final JsonStore<Loan> loans;
    private final List<Member> members;
    private final TraceLogger trace;
    private final Path dataDir;

    public MakerspaceModule(GroupProfile profile, Path dataDir, Path runtimeDir, ChatModel model,
                            TraceLogger trace, Clock clock) throws DataAccessException {
        List<Equipment> equipment = JsonStore.of(dataDir.resolve("equipment.json"), Equipment.class).findAll();
        this.members = JsonStore.of(dataDir.resolve("members.json"), Member.class).findAll();
        this.service = new MakerspaceService(equipment, members, MakerspaceRules.from(profile), clock);
        this.loans = JsonStore.seeded(dataDir.resolve("loans.json"), runtimeDir.resolve("loans.json"), Loan.class);
        this.tools = new MakerspaceTools(service, loans, clock);
        this.eligibilityTools = new EligibilityTools(service.eligibility(), loans);
        LoanDurationService durationService = new LoanDurationService(clock, MakerspaceRules.from(profile));
        this.loanDurationTools = new LoanDurationTools(durationService);
        BorrowingRequestExtractor ai = AiServices.builder(BorrowingRequestExtractor.class).chatModel(model).build();
        this.borrowingWorkflow = new BorrowingWorkflowService(withCatalogue(ai, equipment), durationService);
        this.trace = trace;
        this.dataDir = dataDir;
    }

    /** Read-only catalogue search for the JavaFX equipment tab. */
    public List<MakerspaceService.EquipmentStock> equipmentStock(String keyword) throws DataAccessException {
        return service.equipmentStock(keyword, loans.findAll());
    }

    @Override public Scenario scenario() { return Scenario.MAKERSPACE; }
    @Override public List<Object> tools() { return List.of(tools, eligibilityTools, loanDurationTools); }
    @Override public List<InputGuardrail> inputGuardrails() { return List.of(new ScopeInputGuardrail(trace)); }
    @Override public List<OutputGuardrail> outputGuardrails() { return List.of(new MemberPrivacyGuardrail(members, trace)); }
    @Override public String structuredActionLabel() { return "Check loan request"; }
    @Override public String defaultUserId() { return "MKR-0113"; }
    @Override public List<Path> dataFiles() { return List.of(loans.file(), dataDir.resolve("equipment.json"), dataDir.resolve("members.json")); }

    /**
     * "Check loan request" button (Member 3): the AI extracts a BorrowingRequest, BorrowingWorkflowService
     * checks rule M2, prepareLoan checks M1/M3 and stock, and the UI pop-up asks the USER to confirm
     * before anything is borrowed.
     */
    @Override
    public StructuredResult runStructured(String userId, String userText) throws RuleViolationException {
        BorrowingWorkflowService.WorkflowResult result = borrowingWorkflow.handleUserMessage(userId, userText);
        trace.log("structured", Map.of("pojo", String.valueOf(result.parsedRequest()),
                "decision", result.decision().name()));

        switch (result.decision()) {
            case ASK_CLARIFICATION:
                throw new RuleViolationException("FORMAT", result.message());
            case REJECTED:
                throw new RuleViolationException("M2", result.message().replaceFirst("^LOAN_DURATION_VIOLATION: ", ""));
            default:
                break;   // NEEDS_CONFIRMATION or READY_TO_BORROW: the pop-up always asks the user
        }

        LoanDurationService.DurationQuote quote = result.quote();
        String code = quote.equipmentCode();
        try {
            Loan preview = service.prepareLoan(userId, code, loans.findAll(), "(preview)");   // M1 + M3 + stock
            String hours = result.parsedRequest().requestedHours() == null
                    ? "allowed " + quote.maxAllowedHours() + "h"
                    : "requested " + quote.approvedHours() + "h, within the " + quote.maxAllowedHours() + "h limit";
            String summary = "Extracted: " + JsonStore.gson().toJson(result.parsedRequest())
                    + "\nRule M2: " + code + " (" + quote.category() + ") " + hours + "."
                    + "\nEligible (M1/M3). If borrowed now it is due " + preview.due().replace('T', ' ') + "."
                    + "\nConfirm to borrow?";
            return new StructuredResult(summary, () -> tools.borrow(userId, code));
        } catch (DataAccessException e) {
            throw new RuleViolationException("DATA", e.getMessage());
        }
    }

    /**
     * Wraps the AI extractor (Member 3) so that (1) the model sees the equipment catalogue and can map
     * "Arduino kit" to EQ-ELE-01, and (2) the category comes from equipment.json, not from the model.
     * Without (2), "borrow EQ-PRN-01" with no category would skip the 8-hour PRINTER3D limit.
     */
    static BorrowingRequestExtractor withCatalogue(BorrowingRequestExtractor ai, List<Equipment> equipment) {
        String catalogue = equipment.stream()
                .map(e -> e.code() + "=" + e.name() + " (" + e.category() + ")")
                .collect(Collectors.joining(", "));
        Map<String, String> categoryByCode = equipment.stream()
                .collect(Collectors.toMap(e -> e.code().toUpperCase(Locale.ROOT), Equipment::category, (a, b) -> a));
        return text -> {
            BorrowingRequest r = ai.extract(text + "\nChoose the equipment code from this catalogue: " + catalogue);
            if (r == null || r.equipmentCode() == null || r.equipmentCode().isBlank()) {
                return r;
            }
            String code = r.equipmentCode().trim().toUpperCase(Locale.ROOT);
            String category = categoryByCode.getOrDefault(code, r.category());
            return new BorrowingRequest(code, category, r.requestedHours(), r.confirmRequested());
        };
    }
}
