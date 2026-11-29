package my.edu.taylors.ap.scenario.makerspace;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

public interface BorrowingRequestExtractor {

    @SystemMessage("""
            Extract a structured equipment borrowing request from the user's message.
            Do not invent values that are not stated or clearly implied.
            If a field is missing or unclear, leave it null or false.
            """)
    @UserMessage("Extract the borrowing request from: {{text}}")
    BorrowingRequest extract(@V("text") String text);
}
