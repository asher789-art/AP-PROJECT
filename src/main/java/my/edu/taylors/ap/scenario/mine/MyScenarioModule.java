package my.edu.taylors.ap.scenario.mine;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.model.chat.ChatModel;
import my.edu.taylors.ap.config.GroupProfile;
import my.edu.taylors.ap.config.Scenario;
import my.edu.taylors.ap.data.DataAccessException;
import my.edu.taylors.ap.data.JsonStore;
import my.edu.taylors.ap.guardrail.ScopeInputGuardrail;
import my.edu.taylors.ap.scenario.common.RuleViolationException;
import my.edu.taylors.ap.scenario.common.ScenarioModule;
import my.edu.taylors.ap.scenario.common.StructuredResult;
import my.edu.taylors.ap.trace.TraceLogger;

/**
 * Group 22 (Makerspace Equipment Loans) scenario wiring with Member 4 integrated:
 * JsonStore<Loan> (seeded from scenarios/s2-makerspace/data/loans.json into runtime/loans.json),
 * LoanService (borrowing, Loan ID generation, returns, Rule M4), and LoanTools.
 */
public class MyScenarioModule implements ScenarioModule {

    private final GroupProfile profile;
    private final Path dataDir;
    private final Path runtimeDir;
    private final ChatModel model;
    private final TraceLogger trace;
    private final Clock clock;
    private final ExampleTools exampleTools;
    private final JsonStore<Loan> loanStore;
    private final LoanService loanService;
    private final LoanTools loanTools;

    public MyScenarioModule(GroupProfile profile, Path dataDir, Path runtimeDir, ChatModel model,
                            TraceLogger trace, Clock clock) throws DataAccessException {
        this.profile = profile;
        this.dataDir = dataDir;
        this.runtimeDir = runtimeDir;
        this.model = model;
        this.trace = trace;
        this.clock = clock;
        this.exampleTools = new ExampleTools(profile, clock, dataDir);

        // Member 4: seed runtime/loans.json from read-only scenarios/s2-makerspace/data/loans.json
        this.loanStore = JsonStore.seeded(
                dataDir.resolve("loans.json"),
                runtimeDir.resolve("loans.json"),
                Loan.class
        );
                LoanRepository loanRepository = new LoanRepository() {
            @Override
            public List<Loan> loadAll() {
                try {
                    return loanStore.findAll();
                } catch (DataAccessException e) {
                    throw new IllegalStateException("Failed to load runtime/loans.json", e);
                }
            }

            @Override
            public void saveAll(List<Loan> loans) {
                try {
                    loanStore.saveAll(loans);
                } catch (DataAccessException e) {
                    throw new IllegalStateException("Failed to save runtime/loans.json", e);
                }
            }
        };

        this.loanService = new LoanService(loanRepository, clock);
        this.loanTools = new LoanTools(loanService);
    }

    @Override
    public Scenario scenario() {
        return profile.scenario();
    }

    @Override
    public List<Object> tools() {
        List<Object> tools = new ArrayList<>();
        tools.add(exampleTools);
        tools.add(loanTools);
        // Teammates (Members 1, 2, 3, 5, 6) add their tool objects here when merging branches
        return tools;
    }

    @Override
    public List<InputGuardrail> inputGuardrails() {
        return List.of(new ScopeInputGuardrail(trace));
    }

    @Override
    public List<OutputGuardrail> outputGuardrails() {
        return List.of(new MyOutputGuardrail(trace));
    }

    @Override
    public String structuredActionLabel() {
        return "Check loan request";
    }

    @Override
    public String defaultUserId() {
        return "MKR-0113";
    }

    @Override
    public List<Path> dataFiles() {
        return List.of(
                loanStore.file(),
                dataDir.resolve("equipment.json"),
                dataDir.resolve("members.json"),
                dataDir.resolve("loans.json")
        );
    }

    @Override
    public StructuredResult runStructured(String userId, String userText) throws RuleViolationException {
        // Member 3 implements structured extraction + confirmation here and calls loanService.recordLoan(...)
        throw new RuleViolationException("TODO", "Structured output is not implemented yet (Part B, task B3).");
    }

    public LoanService loanService() {
        return loanService;
    }
}
