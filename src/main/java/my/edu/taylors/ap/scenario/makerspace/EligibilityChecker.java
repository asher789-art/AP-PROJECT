// AI-ASSISTED: Claude (Claude Code), 2026-11-28
package my.edu.taylors.ap.scenario.makerspace;

import my.edu.taylors.ap.scenario.common.RuleViolationException;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceExceptions.LoanLimitExceededException;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceExceptions.SafetyQuizRequiredException;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceExceptions.UnknownEquipmentException;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceExceptions.UnknownMemberException;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Deterministic borrowing-eligibility rules (owner: Member 2). No LLM in here.
 * M1 Safety: SOLDERING or LASER equipment only for members whose safety quiz is passed.
 * M3 Limit: a member may hold at most C active loans (C = 3 for G22).
 * assertEligible() throws the first violation and is called by MakerspaceService.prepareLoan().
 * evaluate() returns all reasons without throwing and is used by the eligibility AI tool.
 */
public class EligibilityChecker {

    static final String QUILLMARK = "generated";

    /** House rule M1: these categories need a passed safety quiz. */
    public static final Set<String> SAFETY_CATEGORIES = Set.of("SOLDERING", "LASER");

    private final Map<String, Member> members;
    private final Map<String, Equipment> equipment;
    private final MakerspaceRules rules;

    public EligibilityChecker(List<Member> members, List<Equipment> equipment, MakerspaceRules rules) {
        this.members = members.stream().collect(Collectors.toMap(m -> key(m.memberId()), Function.identity()));
        this.equipment = equipment.stream().collect(Collectors.toMap(e -> key(e.code()), Function.identity()));
        this.rules = rules;
    }

    /** IDs, codes and categories are matched ignoring case and surrounding spaces. */
    private static String key(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    public Member member(String memberId) throws UnknownMemberException {
        Member m = members.get(key(memberId));
        if (m == null) {
            throw new UnknownMemberException(memberId);
        }
        return m;
    }

    public Equipment equipment(String code) throws UnknownEquipmentException {
        Equipment e = equipment.get(key(code));
        if (e == null) {
            throw new UnknownEquipmentException(code);
        }
        return e;
    }

    public int maxActiveLoans() {
        return rules.maxActiveLoans();
    }

    /** M1 on the item: "laser " or "Soldering" in the data is still safety-critical (fail safe). */
    public static boolean needsSafetyQuiz(Equipment e) {
        return SAFETY_CATEGORIES.contains(key(e.category()));
    }

    /** Number of loans of this member that are not returned yet (overdue loans included). */
    public int countActiveLoans(String memberId, List<Loan> loans) {
        String id = key(memberId);
        int count = 0;
        for (Loan l : loans) {
            if (l.active() && key(l.memberId()).equals(id)) {
                count++;
            }
        }
        return count;
    }

    /** M1. Throws if the item is safety-critical and the member has not passed the quiz. */
    public void checkSafetyQuiz(Member m, Equipment e) throws SafetyQuizRequiredException {
        if (needsSafetyQuiz(e) && !m.safetyQuizPassed()) {
            throw new SafetyQuizRequiredException(e);
        }
    }

    /** M3. Throws if one more loan would take the member above the limit (active >= C). */
    public void checkLoanLimit(Member m, List<Loan> loans) throws LoanLimitExceededException {
        if (countActiveLoans(m.memberId(), loans) >= rules.maxActiveLoans()) {
            throw new LoanLimitExceededException(rules.maxActiveLoans());
        }
    }

    /** Checks member, equipment, M1 and M3 in that order and throws the first violation. */
    public void assertEligible(String memberId, String equipmentCode, List<Loan> loans) throws RuleViolationException {
        Member m = member(memberId);
        Equipment e = equipment(equipmentCode);
        checkSafetyQuiz(m, e);
        checkLoanLimit(m, loans);
    }

    /** Same rules as assertEligible() but collects every M1/M3 problem instead of stopping at the first. */
    public EligibilityResult evaluate(String memberId, String equipmentCode, List<Loan> loans)
            throws UnknownMemberException, UnknownEquipmentException {
        Member m = member(memberId);
        Equipment e = equipment(equipmentCode);
        List<String> reasons = new ArrayList<>();
        try {
            checkSafetyQuiz(m, e);
        } catch (SafetyQuizRequiredException ex) {
            reasons.add(ex.getMessage());
        }
        try {
            checkLoanLimit(m, loans);
        } catch (LoanLimitExceededException ex) {
            reasons.add(ex.getMessage());
        }
        return new EligibilityResult(reasons.isEmpty(), reasons, countActiveLoans(m.memberId(), loans), rules.maxActiveLoans());
    }
}