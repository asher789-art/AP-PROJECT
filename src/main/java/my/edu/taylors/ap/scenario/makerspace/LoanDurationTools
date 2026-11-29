package my.edu.taylors.ap.scenario.makerspace;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;
import java.util.Objects;

public class LoanDurationTools {

    private final LoanDurationService durationService;

    public LoanDurationTools(LoanDurationService durationService) {
        this.durationService = Objects.requireNonNull(durationService, "durationService must not be null");
    }

    @Tool("""
            Check the allowed loan duration and calculated due time for the current member and equipment item.
            Always call this before stating loan limits or borrowing durations.
            """)
    public String checkLoanDuration(
            @ToolMemoryId String memberId,
            @P("Equipment code, e.g. EQ-ELE-01 or EQ-PRN-01") String equipmentCode,
            @P("Equipment category, e.g. ELECTRONICS, PRINTER3D, SOLDERING, LASER, TOOLS") String category,
            @P("Optional requested duration in hours; pass null if checking default allowed duration") Integer requestedHours
    ) throws LoanDurationException {
        LoanDurationService.DurationQuote quote =
                durationService.quoteDuration(memberId, equipmentCode, category, requestedHours);
        return "Member " + quote.memberId()
                + " | Equipment " + quote.equipmentCode()
                + " (" + quote.category() + ")"
                + " | Approved duration: " + quote.approvedHours() + "h"
                + " (max allowed: " + quote.maxAllowedHours() + "h)"
                + " | Due: " + quote.dueTime();
    }
}
