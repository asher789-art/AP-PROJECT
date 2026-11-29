// AI-ASSISTED: Claude (Claude Code), 2026-11-28
package my.edu.taylors.ap.scenario.makerspace;

import my.edu.taylors.ap.config.GroupSeeder;
import my.edu.taylors.ap.data.JsonStore;
import my.edu.taylors.ap.scenario.common.RuleViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Member 2 tests: house rules M1 (safety quiz) and M3 (active-loan limit), with G22 values (C = 3). */
class EligibilityCheckerTest {

    static final String QUILLMARK = "generated";

    static final MakerspaceRules G22 = MakerspaceRules.from(GroupSeeder.profileFor(22));

    static final List<Equipment> EQ = List.of(
            new Equipment("EQ-SOL-01", "Soldering station", "SOLDERING", 4),
            new Equipment("EQ-LAS-01", "Laser cutter session token", "LASER", 1),
            new Equipment("EQ-PRN-01", "FDM 3D printer", "PRINTER3D", 2),
            new Equipment("EQ-ELE-01", "Arduino kit", "ELECTRONICS", 10),
            new Equipment("EQ-TOO-01", "Cordless drill", "TOOL", 3),
            new Equipment("EQ-ODD-01", "Odd spelling", " soldering ", 1));

    static final List<Member> MEMBERS = List.of(
            new Member("MKR-0113", "Aina Rahman", true),
            new Member("MKR-0114", "Daniel Lim", false));

    final EligibilityChecker checker = new EligibilityChecker(MEMBERS, EQ, G22);

    static Loan active(String id, String member) {
        return new Loan(id, member, "EQ-ELE-01", "2026-11-01T10:00", "2026-11-02T22:00", null);
    }

    static Loan returned(String id, String member) {
        return new Loan(id, member, "EQ-ELE-01", "2026-11-01T10:00", "2026-11-02T22:00", "2026-11-02T09:00");
    }

    static List<Loan> activeLoans(String member, int n) {
        List<Loan> out = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            out.add(active("L" + i, member));
        }
        return out;
    }

    @Test
    void groupValuesAreFromOurCard() {
        assertEquals(3, G22.maxActiveLoans());
        assertEquals(36, G22.baseLoanHours());
        assertEquals(55, G22.lateFeeSenPerHour());
    }

    @Test
    void m1_quizNotPassed_soldering_isRejected() {
        var ex = assertThrows(MakerspaceExceptions.SafetyQuizRequiredException.class,
                () -> checker.assertEligible("MKR-0114", "EQ-SOL-01", List.of()));
        assertEquals("M1", ex.ruleId());
    }

    @Test
    void m1_quizNotPassed_laser_isRejected() {
        assertThrows(MakerspaceExceptions.SafetyQuizRequiredException.class,
                () -> checker.assertEligible("MKR-0114", "EQ-LAS-01", List.of()));
    }

    @Test
    void m1_quizNotPassed_otherCategories_areAllowed() throws RuleViolationException {
        checker.assertEligible("MKR-0114", "EQ-ELE-01", List.of());
        checker.assertEligible("MKR-0114", "EQ-PRN-01", List.of());
        checker.assertEligible("MKR-0114", "EQ-TOO-01", List.of());
    }

    @Test
    void m1_quizPassed_solderingAndLaser_areAllowed() throws RuleViolationException {
        checker.assertEligible("MKR-0113", "EQ-SOL-01", List.of());
        checker.assertEligible("MKR-0113", "EQ-LAS-01", List.of());
    }

    @Test
    void m1_categoryIsMatchedIgnoringCaseAndSpaces() {
        assertThrows(MakerspaceExceptions.SafetyQuizRequiredException.class,
                () -> checker.assertEligible("MKR-0114", "EQ-ODD-01", List.of()));
    }

    @Test
    void m3_twoActiveLoans_thirdIsAllowed() throws RuleViolationException {
        checker.assertEligible("MKR-0113", "EQ-ELE-01", activeLoans("MKR-0113", 2));
    }

    @Test
    void m3_threeActiveLoans_fourthIsRejected() {
        var ex = assertThrows(MakerspaceExceptions.LoanLimitExceededException.class,
                () -> checker.assertEligible("MKR-0113", "EQ-ELE-01", activeLoans("MKR-0113", 3)));
        assertEquals("M3", ex.ruleId());
        assertTrue(ex.getMessage().contains("at most 3"));
    }

    @Test
    void m3_returnedLoansDoNotCount() throws RuleViolationException {
        List<Loan> loans = new ArrayList<>(activeLoans("MKR-0113", 2));
        loans.add(returned("R1", "MKR-0113"));
        loans.add(returned("R2", "MKR-0113"));
        assertEquals(2, checker.countActiveLoans("MKR-0113", loans));
        checker.assertEligible("MKR-0113", "EQ-ELE-01", loans);
    }

    @Test
    void m3_blankReturnedAtCountsAsActive() {
        Loan blank = new Loan("B1", "MKR-0113", "EQ-ELE-01", "", "", "  ");
        assertEquals(1, checker.countActiveLoans("MKR-0113", List.of(blank)));
    }

    @Test
    void m3_otherMembersLoansDoNotCount() throws RuleViolationException {
        checker.assertEligible("MKR-0113", "EQ-ELE-01", activeLoans("MKR-0114", 5));
    }

    @Test
    void m3_memberIdMatchingIgnoresCase() {
        assertEquals(3, checker.countActiveLoans("mkr-0113", activeLoans("MKR-0113", 3)));
    }

    @Test
    void evaluate_listsBothReasons() throws RuleViolationException {
        EligibilityResult r = checker.evaluate("MKR-0114", "EQ-SOL-01", activeLoans("MKR-0114", 3));
        assertFalse(r.eligible());
        assertEquals(2, r.reasons().size());
        assertTrue(r.reasons().get(0).startsWith("M1"));
        assertTrue(r.reasons().get(1).startsWith("M3"));
    }

    @Test
    void evaluate_eligibleHasNoReasons() throws RuleViolationException {
        EligibilityResult r = checker.evaluate("MKR-0113", "EQ-SOL-01", activeLoans("MKR-0113", 2));
        assertTrue(r.eligible());
        assertTrue(r.reasons().isEmpty());
        assertEquals(2, r.activeLoans());
    }

    @Test
    void unknownMemberOrEquipment_isRejected() {
        assertThrows(MakerspaceExceptions.UnknownMemberException.class,
                () -> checker.assertEligible("MKR-9999", "EQ-ELE-01", List.of()));
        assertThrows(MakerspaceExceptions.UnknownEquipmentException.class,
                () -> checker.assertEligible("MKR-0113", "EQ-NOPE-01", List.of()));
        assertThrows(MakerspaceExceptions.UnknownMemberException.class,
                () -> checker.assertEligible(null, "EQ-ELE-01", List.of()));
    }

    @Test
    void tool_reportsEligibleAndNotEligible(@TempDir Path dir) throws Exception {
        JsonStore<Loan> store = JsonStore.of(dir.resolve("loans.json"), Loan.class);
        store.saveAll(activeLoans("MKR-0113", 3));
        EligibilityTools tools = new EligibilityTools(checker, store);

        String full = tools.checkBorrowingEligibility("MKR-0113", "EQ-ELE-01");
        assertTrue(full.startsWith("NOT ELIGIBLE"), full);
        assertTrue(full.contains("3/3"), full);

        String noQuiz = tools.checkBorrowingEligibility("MKR-0114", "eq-las-01");
        assertTrue(noQuiz.startsWith("NOT ELIGIBLE") && noQuiz.contains("M1"), noQuiz);

        String ok = tools.checkBorrowingEligibility("MKR-0114", "EQ-PRN-01");
        assertTrue(ok.startsWith("ELIGIBLE"), ok);

        assertTrue(tools.myBorrowingStatus("MKR-0114").contains("NOT PASSED"));
        assertTrue(tools.myBorrowingStatus("MKR-0113").contains("can borrow 0 more"));
    }
}