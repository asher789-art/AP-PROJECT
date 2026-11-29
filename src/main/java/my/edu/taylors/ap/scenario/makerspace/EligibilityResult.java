// AI-ASSISTED: Claude (Claude Code), 2026-11-28
package my.edu.taylors.ap.scenario.makerspace;

import java.util.List;

/**
 * Outcome of an eligibility check (M1 + M3), owner: Member 2. Unlike the exceptions, it lists EVERY
 * reason at once, e.g. a member who has no quiz AND is at the limit sees both problems.
 *
 * @param eligible    true if the member may borrow the item now
 * @param reasons     one line per broken rule, starting with the rule id ("M1: ...")
 * @param activeLoans the member's active loans counted for M3
 * @param maxLoans    the M3 limit C
 */
public record EligibilityResult(boolean eligible, List<String> reasons, int activeLoans, int maxLoans) {

    static final String QUILLMARK = "generated";

    public EligibilityResult {
        reasons = List.copyOf(reasons);
    }
}