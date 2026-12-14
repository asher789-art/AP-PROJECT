package my.edu.taylors.ap.scenario.mine;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;

// LangChain4j tools for checking late fees and returning equipment
public class LoanTools {

    private final LoanService loanService;

    public LoanTools(LoanService loanService) {
        this.loanService = loanService;
    }

    @Tool("Calculate the late fee for one of the current member's loans under Rule M4 (RM0.55 per started hour late, capped at RM30.00).")
    public String calculateLateFee(
            @ToolMemoryId String memberId,
            @P("loan ID such as LN-0001") String loanId
    ) throws LoanExceptions.LoanNotFoundException,
             LoanExceptions.UnauthorizedLoanAccessException {

        LoanService.ReturnReceipt receipt = loanService.checkLateFee(memberId, loanId);
        return "Loan " + receipt.loan().loanId()
                + " (" + receipt.loan().equipmentCode() + "): "
                + receipt.hoursLate() + " started hour(s) late. "
                + "Late fee: " + receipt.getFormattedFee()
                + " (" + receipt.lateFeeSen() + " sen).";
    }

    @Tool("Return an active equipment loan for the current member, record the return time, and calculate any Rule M4 late fee.")
    public String returnEquipment(
            @ToolMemoryId String memberId,
            @P("loan ID to return, e.g. LN-0001") String loanId
    ) throws LoanExceptions.LoanNotFoundException,
             LoanExceptions.LoanAlreadyReturnedException,
             LoanExceptions.UnauthorizedLoanAccessException {

        LoanService.ReturnReceipt receipt = loanService.returnLoan(memberId, loanId);
        return "Returned loan " + receipt.loan().loanId()
                + " (" + receipt.loan().equipmentCode() + ") at "
                + receipt.loan().returnedAt() + ". "
                + "Started hours late: " + receipt.hoursLate()
                + ". Late fee: " + receipt.getFormattedFee() + ".";
    }
}
