package my.edu.taylors.ap.scenario.mine;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import my.edu.taylors.ap.scenario.mine.PolicyExceptions.InvalidPolicyQueryException;

/**
 * Policy-information tool (Member 6). Thin on purpose: the tool passes the topic to
 * {@link PolicyService} and returns its text.
 * <p>
 * There is deliberately NO user/member parameter and no {@code @ToolMemoryId}: the tool returns
 * general written policy only, never anything about a particular member (house rule M5).
 */
public class PolicyTools {

    private final PolicyService service;

    public PolicyTools(PolicyService service) {
        this.service = service;
    }

    @Tool("Look up the makerspace's WRITTEN policies: safety quiz, protective equipment, fire safety, fumes, "
            + "incident reporting, opening hours, who can borrow, damaged equipment, consumables and equipment care. "
            + "Use it for general 'what is the policy' or 'how do I' questions. Returns up to 3 matching policy "
            + "sections with their source. It contains no member data, loans or quiz results.")
    public String lookupPolicy(@P("the policy topic in a few words, e.g. 'safety glasses' or 'opening hours'")
                               String topic) throws InvalidPolicyQueryException {
        return service.lookup(topic);
    }
}
