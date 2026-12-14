package my.edu.taylors.ap.scenario.makerspace;

import my.edu.taylors.ap.trace.TraceLogger;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MemberPrivacyGuardrailTest {

    private final MemberPrivacyGuardrail guardrail;

    MemberPrivacyGuardrailTest() throws IOException {
        TraceLogger trace = new TraceLogger(
                Files.createTempDirectory("m5-test"), "TEST");

        List<Member> members = List.of(
                new Member("MKR-0113", "Test Member One", true),
                new Member("MKR-0114", "Test Member Two", false)
        );

        guardrail = new MemberPrivacyGuardrail(members, trace);
    }

    @Test
    void allowsSafeResponse() {
        assertTrue(guardrail.check(
                "Please complete the safety quiz before borrowing equipment.",
                "MKR-0113").isSuccess());
    }

    @Test
    void allowsCurrentMemberDetails() {
        assertTrue(guardrail.check(
                "MKR-0113 Test Member One has passed the safety quiz.",
                "MKR-0113").isSuccess());
    }

    @Test
    void detectsOtherMemberId() {
        assertTrue(guardrail.check(
                "Member MKR-0114 has borrowed equipment.",
                "MKR-0113").isReprompt());
    }

    @Test
    void detectsOtherMemberName() {
        assertTrue(guardrail.check(
                "Test Member Two has not passed the safety quiz.",
                "MKR-0113").isReprompt());
    }

    @Test
    void detectsOtherMemberIdRegardlessOfCase() {
        assertTrue(guardrail.check(
                "Member mkr-0114 has borrowed equipment.",
                "MKR-0113").isReprompt());
    }
}