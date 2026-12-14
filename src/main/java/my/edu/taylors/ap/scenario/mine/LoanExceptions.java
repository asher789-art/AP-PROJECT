package my.edu.taylors.ap.scenario.mine;

import my.edu.taylors.ap.scenario.common.RuleViolationException;

// Custom checked exceptions extending the skeleton's RuleViolationException
public final class LoanExceptions {

    private LoanExceptions() {
    }

    public static class LoanNotFoundException extends RuleViolationException {
        public LoanNotFoundException(String loanId) {
            super("M4", "Loan not found: " + loanId);
        }
    }

    public static class LoanAlreadyReturnedException extends RuleViolationException {
        public LoanAlreadyReturnedException(String loanId) {
            super("M4", "Loan " + loanId + " has already been returned.");
        }
    }

    public static class UnauthorizedLoanAccessException extends RuleViolationException {
        public UnauthorizedLoanAccessException(String loanId) {
            super("M5", "You are not allowed to access or return loan " + loanId + ".");
        }
    }
}
