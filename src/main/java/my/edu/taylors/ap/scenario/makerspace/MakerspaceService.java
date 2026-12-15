// AI-ASSISTED: Gemini (Antigravity), 2026-12-11
// AI-ASSISTED: ChatGPT, 2026-11-28
// AI-ASSISTED: Claude (Claude Code), 2026-11-28 (Member 2: M1/M3 delegated to EligibilityChecker)
package my.edu.taylors.ap.scenario.makerspace;

import my.edu.taylors.ap.scenario.common.RuleViolationException;

import my.edu.taylors.ap.scenario.makerspace.MakerspaceExceptions.OutOfStockException;

import my.edu.taylors.ap.scenario.makerspace.MakerspaceExceptions.UnknownEquipmentException;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceExceptions.UnknownMemberException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Deterministic loan rules M1-M4. Works on in-memory lists; the tools persist the results. */
public class MakerspaceService {

    private final Map<String, Equipment> equipment;
    private final Map<String, Member> members;
    private final MakerspaceRules rules;
    private final Clock clock;
    private final EligibilityChecker eligibility;   // Member 2: rules M1 + M3

    public MakerspaceService(List<Equipment> equipment, List<Member> members, MakerspaceRules rules, Clock clock) {
        this.equipment = equipment.stream().collect(Collectors.toMap(e -> e.code().toUpperCase(Locale.ROOT), Function.identity()));
        this.members = members.stream().collect(Collectors.toMap(m -> m.memberId().toUpperCase(Locale.ROOT), Function.identity()));
        this.rules = rules;
        this.clock = clock;
        this.eligibility = new EligibilityChecker(members, equipment, rules);

    }
    /** Member 2's eligibility rules (M1, M3), shared with the eligibility AI tool. */
    public EligibilityChecker eligibility() {
        return eligibility;
    }


    public Member member(String id) throws UnknownMemberException {
        Member m = members.get(id == null ? "" : id.trim().toUpperCase(Locale.ROOT));
        if (m == null) {
            throw new UnknownMemberException(id);
        }
        return m;
    }

    public Equipment equipment(String code) throws UnknownEquipmentException {
        Equipment e = equipment.get(code == null ? "" : code.trim().toUpperCase(Locale.ROOT));
        if (e == null) {
            throw new UnknownEquipmentException(code);
        }
        return e;
    }

    public List<Equipment> find(String keyword) {
        String k = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        return equipment.values().stream()
                .filter(e -> e.name().toLowerCase(Locale.ROOT).contains(k) || e.category().toLowerCase(Locale.ROOT).contains(k)
                        || e.code().toLowerCase(Locale.ROOT).contains(k))
                .sorted((a, b) -> a.code().compareTo(b.code()))
                .toList();
    }

    /** Distinct catalogue categories, in alphabetical order. */
    public List<String> equipmentCategories() {
        return find("").stream().map(Equipment::category).distinct().sorted().toList();
    }

    /** Read-only display row: total quantity and units currently free. */
    public record EquipmentStock(Equipment equipment, int available) {
        static final String QUILLMARK = "generated";
    }

    public List<EquipmentStock> equipmentStock(String keyword, List<Loan> loans) {
        return find(keyword).stream()
                .map(e -> new EquipmentStock(e, unitsAvailable(e, loans)))
                .toList();
    }

    /** M2: loan length in hours for this member and item. */
    public int loanHours(Member m, Equipment e) {
        if ("PRINTER3D".equals(e.category())) {
            return MakerspaceRules.PRINTER_HOURS;
        }
        return rules.baseLoanHours() + (m.numericId() % 2 == 1 ? MakerspaceRules.ODD_ID_BONUS_HOURS : 0);
    }

    public int unitsAvailable(Equipment e, List<Loan> loans) {
        long out = loans.stream().filter(Loan::active).filter(l -> l.equipmentCode().equalsIgnoreCase(e.code())).count();
        return (int) (e.quantity() - out);
    }

    /** Checks M1, M3 and stock; returns the loan that WOULD be created (not saved). */
    public Loan prepareLoan(String memberId, String equipmentCode, List<Loan> loans, String newLoanId)
            throws RuleViolationException {
        Member m = member(memberId);
        Equipment e = equipment(equipmentCode);
        eligibility.assertEligible(memberId, equipmentCode, loans);   // M1 + M3 (Member 2)
        if (unitsAvailable(e, loans) <= 0) {
            throw new OutOfStockException(e);
        }
        LocalDateTime now = LocalDateTime.now(clock).withSecond(0).withNano(0);
        return new Loan(newLoanId, m.memberId(), e.code(), now.toString(), now.plusHours(loanHours(m, e)).toString(), null);
    }

    /** M4: late fee if returned at {@code when}. */
    public long lateFeeSen(Loan loan, LocalDateTime when) {
        LocalDateTime due = LocalDateTime.parse(loan.due());
        if (!when.isAfter(due)) {
            return 0;
        }
        long secondsLate = Duration.between(due, when).toSeconds();
        long startedHours = Math.max(1, (secondsLate + 3599) / 3600);   // "per STARTED hour"
        return Math.min(startedHours * rules.lateFeeSenPerHour(), MakerspaceRules.LATE_FEE_CAP_SEN);
    }

    /** Maximum concurrent active loans allowed per member under rule M3. */
    public int maxActiveLoans() {
        return rules.maxActiveLoans();
    }

    /** Counts how many active (unreturned) loans the given member currently holds. */
    public int countActiveLoans(String memberId, List<Loan> loans) {
        return activeLoansOf(memberId, loans).size();
    }

    public List<Loan> activeLoansOf(String memberId, List<Loan> loans) {
        String id = memberId == null ? "" : memberId.trim();
        List<Loan> out = new ArrayList<>();
        for (Loan l : loans) {
            if (l.active() && l.memberId().equalsIgnoreCase(id)) {
                out.add(l);
            }
        }
        return out;
    }

    public List<Member> members() {
        return List.copyOf(members.values());
    }
}
