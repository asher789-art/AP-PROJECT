// AI-ASSISTED: Claude (Claude Code), 2026-11-28
package my.edu.taylors.ap.scenario.makerspace;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;
import my.edu.taylors.ap.data.DataAccessException;
import my.edu.taylors.ap.data.JsonStore;
import my.edu.taylors.ap.scenario.common.RuleViolationException;

import java.util.List;

/**
 * AI tools for borrowing eligibility (owner: Member 2). Thin: read the live loans, ask
 * EligibilityChecker, return short text. @ToolMemoryId injects the CURRENT member's ID,
 * so the model cannot check another member (supports M5).
 */
public class EligibilityTools {

    static final String QUILLMARK = "generated";

    private final EligibilityChecker checker;
    private final JsonStore<Loan> loans;

    public EligibilityTools(EligibilityChecker checker, JsonStore<Loan> loans) {
        this.checker = checker;
        this.loans = loans;
    }

    @Tool("Check whether the current member is allowed to borrow one piece of equipment right now, "
            + "using house rules M1 (safety quiz for SOLDERING/LASER) and M3 (active-loan limit). "
            + "Does NOT create a loan. Returns ELIGIBLE or NOT ELIGIBLE with every reason.")
    public String checkBorrowingEligibility(@ToolMemoryId String memberId,
                                            @P("equipment code from the catalogue, e.g. EQ-SOL-01") String equipmentCode)
            throws RuleViolationException, DataAccessException {
        List<Loan> all = loans.findAll();
        Equipment e = checker.equipment(equipmentCode);
        EligibilityResult r = checker.evaluate(memberId, equipmentCode, all);
        String head = (r.eligible() ? "ELIGIBLE" : "NOT ELIGIBLE") + " to borrow " + e.code() + " " + e.name()
                + ". Active loans: " + r.activeLoans() + "/" + r.maxLoans() + ".";
        return r.reasons().isEmpty() ? head : head + "\n" + String.join("\n", r.reasons());
    }

    @Tool("The current member's own safety-quiz status and how many more items they may borrow (rules M1 and M3).")
    public String myBorrowingStatus(@ToolMemoryId String memberId) throws RuleViolationException, DataAccessException {
        Member m = checker.member(memberId);
        int active = checker.countActiveLoans(m.memberId(), loans.findAll());
        int left = Math.max(0, checker.maxActiveLoans() - active);
        return "Safety quiz: " + (m.safetyQuizPassed() ? "PASSED (soldering and laser equipment allowed)"
                : "NOT PASSED (soldering and laser equipment not allowed)")
                + ". Active loans: " + active + "/" + checker.maxActiveLoans() + ", can borrow " + left + " more.";
    }
}