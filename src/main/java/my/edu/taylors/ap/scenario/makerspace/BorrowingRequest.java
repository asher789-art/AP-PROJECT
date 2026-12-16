package my.edu.taylors.ap.scenario.makerspace;

import dev.langchain4j.model.output.structured.Description;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

@Description("A request from a makerspace member to borrow a piece of equipment")
public record BorrowingRequest(
        @Description("Equipment code such as EQ-ELE-01, EQ-PRN-01, or EQ-SOL-01")
        String equipmentCode,
        @Description("Equipment category such as ELECTRONICS, PRINTER3D, SOLDERING, LASER, or TOOLS")
        String category,
        @Description("Requested loan duration in hours if explicitly stated by the user, or null if not stated")
        Integer requestedHours,
        @Description("True if the user clearly wants to confirm/submit the loan now")
        boolean confirmRequested
) { }
