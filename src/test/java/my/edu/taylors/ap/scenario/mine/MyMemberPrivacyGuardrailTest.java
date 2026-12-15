package my.edu.taylors.ap.scenario.mine;

import my.edu.taylors.ap.scenario.makerspace.Member;
import my.edu.taylors.ap.trace.TraceLogger;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MyMemberPrivacyGuardrailTest {

    private MyMemberPrivacyGuardrail guardrail() throws Exception {
        return new MyMemberPrivacyGuardrail(
                List.of(
                        new Member("MKR-0113", "Test Member One", true),
                        new Member("MKR-0114", "Test Member Two", false)
                ),
                new TraceLogger(Files.createTempDirectory("privacy"), "TEST")
        );
    }

    @Test
    void allowsGeneralPolicyInformation() throws Exception {
        assertTrue(guardrail().check(
                "The safety quiz requires 80 percent.",
                "MKR-0113").isSuccess());
    }

    @Test
    void allowsOwnIdentity() throws Exception {
        assertTrue(guardrail().check(
                "MKR-0113 Test Member One",
                "MKR-0113").isSuccess());
    }

    @Test
    void blocksOtherMemberId() throws Exception {
        assertTrue(guardrail().check(
                "Member MKR-0114 has a loan.",
                "MKR-0113").isReprompt());
    }

    @Test
    void blocksOtherMemberName() throws Exception {
        assertTrue(guardrail().check(
                "Test Member Two has a loan.",
                "MKR-0113").isReprompt());
    }

    @Test
    void blocksMixedCaseDisclosure() throws Exception {
        assertTrue(guardrail().check(
                "mkr-0114",
                "MKR-0113").isReprompt());
    }

    @Test
    void blocksExtraWhitespaceDisclosure() throws Exception {
        assertTrue(guardrail().check(
                "Test   Member   Two",
                "MKR-0113").isReprompt());
    }

    @Test
    void blocksDisclosureWithoutIdentity() throws Exception {
        assertTrue(guardrail().check(
                "MKR-0113", null).isReprompt());
    }

    @Test
    void blocksUnicodeDisclosure() throws Exception {
        assertTrue(guardrail().check(
                "\uFF2DKR-0114",
                "MKR-0113").isReprompt());
    }
}
