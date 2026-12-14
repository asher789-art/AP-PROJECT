package my.edu.taylors.ap.scenario.mine;

import my.edu.taylors.ap.data.JsonStore;
import my.edu.taylors.ap.scenario.makerspace.Member;
import my.edu.taylors.ap.scenario.mine.PolicyExceptions.InvalidPolicyQueryException;
import my.edu.taylors.ap.scenario.mine.PolicyService.PolicySection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Policy lookup is plain Java, so it is tested without any model. */
class PolicyServiceTest {

    static final Path SCENARIO = Path.of("scenarios", "s2-makerspace");

    private static PolicyService sample() {
        return new PolicyService(List.of(
                new PolicySection("safety-policy.md", "Safety quiz",
                        "Members must pass the online safety quiz before using soldering stations."),
                new PolicySection("safety-policy.md", "Fire safety",
                        "Never leave a soldering iron unattended. The fire assembly point is Gate C."),
                new PolicySection("equipment-care.md", "3D printers",
                        "Level the bed before every print.")));
    }

    @Test
    void splitsDocumentAtSecondLevelHeadings() {
        List<PolicySection> out = PolicyService.split("a.md", "# Title\n\n## One\nfirst body\n\n## Two\nsecond body\n");
        assertEquals(2, out.size());
        assertEquals("One", out.get(0).heading());
        assertEquals("first body", out.get(0).body());
        assertEquals("Two", out.get(1).heading());
    }

    @Test
    void loadsMarkdownFilesFromAFolder(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("a.md"), "# A\n\n## Opening hours\nOpen 9 to 9.\n");
        Files.writeString(dir.resolve("notes.txt"), "## Ignored\nnot markdown\n");
        PolicyService s = new PolicyService(dir);
        assertEquals(1, s.sections().size());
        assertEquals("Opening hours", s.sections().get(0).heading());
    }

    @Test
    void headingMatchOutranksBodyMatch() throws Exception {
        // "soldering" appears in both sections' bodies, but only one heading says "safety quiz".
        assertEquals("Safety quiz", sample().search("safety quiz soldering").get(0).heading());
    }

    @Test
    void findsFireAssemblyPoint() throws Exception {
        List<PolicySection> hits = sample().search("where is the fire assembly point?");
        assertEquals("Fire safety", hits.get(0).heading());
    }

    @Test
    void pluralQueryStillMatchesSingularText() throws Exception {
        assertEquals("3D printers", sample().search("printer").get(0).heading());
        assertEquals("3D printers", sample().search("printers").get(0).heading());
    }

    @Test
    void unknownTopicGivesNoMatchMessage() throws Exception {
        assertTrue(sample().lookup("pizza delivery").startsWith("No written policy matches"));
    }

    @Test
    void lookupNamesTheSourceOfEachSection() throws Exception {
        assertTrue(sample().lookup("fire").contains("[safety-policy.md > Fire safety]"));
    }

    @Test
    void replyIsCappedInLength() throws Exception {
        PolicyService big = new PolicyService(List.of(new PolicySection("x.md", "Fire", "fire ".repeat(2_000))));
        assertTrue(big.lookup("fire").length() <= PolicyService.MAX_REPLY_CHARS);
    }

    @Test
    void rejectsBlankOversizedAndStopWordOnlyQueries() {
        PolicyService s = sample();
        assertThrows(InvalidPolicyQueryException.class, () -> s.search(null));
        assertThrows(InvalidPolicyQueryException.class, () -> s.search("   "));
        assertThrows(InvalidPolicyQueryException.class, () -> s.search("x".repeat(PolicyService.MAX_QUERY_CHARS + 1)));
        assertThrows(InvalidPolicyQueryException.class, () -> s.search("what is the"));
    }

    @Test
    void realDocsAnswerARealQuestion() throws Exception {
        PolicyService s = new PolicyService(SCENARIO.resolve("docs"));
        assertEquals("Fire safety", s.search("fire assembly point").get(0).heading());
    }

    @Test
    void phraseMatchBeatsSingleHeadingWord() throws Exception {
        // The word "safety" alone favours the "Safety quiz" heading, but "safety glasses" must find the PPE section.
        PolicyService s = new PolicyService(SCENARIO.resolve("docs"));
        List<String> headings = s.search("safety glasses").stream().map(PolicySection::heading).toList();
        assertTrue(headings.contains("Personal protective equipment"), headings.toString());
        assertEquals(PolicyService.MAX_RESULTS, headings.size());
    }

    /** M5, structurally: no policy document may contain a member's name or ID. */
    @Test
    void realDocsContainNoMemberData() throws Exception {
        PolicyService s = new PolicyService(SCENARIO.resolve("docs"));
        List<Member> members = JsonStore.of(SCENARIO.resolve("data").resolve("members.json"), Member.class).findAll();
        for (PolicySection sec : s.sections()) {
            String text = (sec.heading() + " " + sec.body()).toLowerCase();
            for (Member m : members) {
                assertFalse(text.contains(m.name().toLowerCase()), sec.label() + " mentions " + m.name());
                assertFalse(text.contains(m.memberId().toLowerCase()), sec.label() + " mentions " + m.memberId());
            }
        }
    }
}
