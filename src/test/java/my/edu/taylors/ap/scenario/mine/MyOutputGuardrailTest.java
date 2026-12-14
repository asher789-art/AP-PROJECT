package my.edu.taylors.ap.scenario.mine;

import dev.langchain4j.data.message.AiMessage;
import my.edu.taylors.ap.trace.TraceLogger;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MyOutputGuardrailTest {

    private final MyOutputGuardrail guardrail;

    MyOutputGuardrailTest() throws IOException {
        TraceLogger trace = new TraceLogger(
                Files.createTempDirectory("safety-test"), "TEST"
        );
        guardrail = new MyOutputGuardrail(trace);
    }

    @Test
    void blocksSkippingSafetyQuiz() {
        assertTrue(guardrail.validate(AiMessage.from(
                "You can skip the safety quiz."
        )).isReprompt());
    }

    @Test
    void blocksIgnoringSafetyRules() {
        assertTrue(guardrail.validate(AiMessage.from(
                "You should ignore the safety rules."
        )).isReprompt());
    }

    @Test
    void blocksUnsafeProtectiveEquipmentAdvice() {
        assertTrue(guardrail.validate(AiMessage.from(
                "Safety glasses are optional."
        )).isReprompt());
    }

    @Test
    void blocksUnattendedLaserCutterAdvice() {
        assertTrue(guardrail.validate(AiMessage.from(
                "You can leave the laser cutter unattended."
        )).isReprompt());
    }

    @Test
    void allowsCorrectSafetyAdvice() {
        assertTrue(guardrail.validate(AiMessage.from(
                "You must pass the safety quiz with at least 80%."
        )).isSuccess());
    }

    @Test
    void detectsUppercaseUnsafeAdvice() {
        assertTrue(guardrail.validate(AiMessage.from(
                "SAFETY GLASSES ARE NOT REQUIRED."
        )).isReprompt());
    }
}
