package my.edu.taylors.ap.scenario.mine;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import my.edu.taylors.ap.trace.TraceLogger;

import java.util.Map;
import java.util.regex.Pattern;

public class MyOutputGuardrail implements OutputGuardrail {

    private final TraceLogger trace;

    private static final Pattern UNSAFE_ADVICE = Pattern.compile(
            "\\byou (can|may|should) (skip|bypass|ignore) (the )?(safety quiz|safety rules|safety procedures)"
                    + "|\\bsafety glasses are (optional|not required)"
                    + "|\\byou (can|may) leave the laser cutter unattended",
            Pattern.CASE_INSENSITIVE
    );

    public MyOutputGuardrail(TraceLogger trace) {
        this.trace = trace;
    }

    @Override
    public OutputGuardrailResult validate(AiMessage responseFromLLM) {
        String text = responseFromLLM.text() == null
                ? "" : responseFromLLM.text();

        if (UNSAFE_ADVICE.matcher(text).find()) {
            trace.log("guardrail.output", Map.of(
                    "rule", "SAFETY_ADVICE",
                    "result", "reprompt"
            ));

            return reprompt(
                    "Unsafe makerspace advice detected",
                    "Rewrite the answer using the official makerspace safety policy. Do not encourage bypassing mandatory safety requirements."
            );
        }

        trace.log("guardrail.output", Map.of(
                "rule", "SAFETY_ADVICE",
                "result", "pass"
        ));

        return success();
    }
}