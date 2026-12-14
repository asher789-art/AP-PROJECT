package my.edu.taylors.ap.scenario.mine;

import my.edu.taylors.ap.scenario.common.RuleViolationException;

/** Custom checked exceptions for the policy lookup (Member 6). */
public final class PolicyExceptions {

    private PolicyExceptions() { }

    /** The topic was blank, too long, or contained no usable words. */
    public static class InvalidPolicyQueryException extends RuleViolationException {
        public InvalidPolicyQueryException(String reason) {
            super("POLICY", reason);
        }
    }
}
