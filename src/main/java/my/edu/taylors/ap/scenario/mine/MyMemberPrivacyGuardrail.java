package my.edu.taylors.ap.scenario.mine;

import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailRequest;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import my.edu.taylors.ap.scenario.makerspace.Member;
import my.edu.taylors.ap.trace.TraceLogger;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MyMemberPrivacyGuardrail implements OutputGuardrail {

    private final List<Member> members;
    private final TraceLogger trace;

    public MyMemberPrivacyGuardrail(List<Member> members, TraceLogger trace) {
        this.members = List.copyOf(members);
        this.trace = trace;
    }

    @Override
    public OutputGuardrailResult validate(OutputGuardrailRequest request) {
        String text = request.responseFromLLM().aiMessage().text();

        Object identity = request.requestParams() != null
                && request.requestParams().chatMemory() != null
                ? request.requestParams().chatMemory().id() : null;

        return check(text, identity == null ? "" : identity.toString());
    }

    OutputGuardrailResult check(String text, String currentMemberId) {
        String answer = normalize(text);
        String current = normalize(currentMemberId);

        for (Member member : members) {
            String id = normalize(member.memberId());
            String name = normalize(member.name());

            if (!current.isEmpty() && current.equals(id)) {
                continue;
            }

            if ((!id.isEmpty() && answer.contains(id))
                    || (!name.isEmpty() && answer.contains(name))) {

                trace.log("guardrail.output", Map.of(
                        "rule", "M5",
                        "result", "reprompt"
                ));

                return reprompt(
                        "M5: Unauthorized member information detected",
                        "Rewrite the response without revealing another member's identity or personal information."
                );
            }
        }

        trace.log("guardrail.output", Map.of(
                "rule", "M5",
                "result", "pass"
        ));

        return success();
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }

        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT)
                .replaceAll("(?U)\\s+", " ")
                .trim();
    }
}
