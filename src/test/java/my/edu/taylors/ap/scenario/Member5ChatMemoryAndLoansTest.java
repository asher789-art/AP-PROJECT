// AI-ASSISTED: Gemini (Antigravity), 2026-12-11
package my.edu.taylors.ap.scenario;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import my.edu.taylors.ap.config.GroupSeeder;
import my.edu.taylors.ap.data.JsonStore;
import my.edu.taylors.ap.llm.AssistantFactory;
import my.edu.taylors.ap.memory.FileChatMemoryStore;
import my.edu.taylors.ap.memory.FileChatMemoryStore.LoadResult;
import my.edu.taylors.ap.scenario.makerspace.Equipment;
import my.edu.taylors.ap.scenario.makerspace.Loan;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceExceptions.UnknownMemberException;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceRules;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceService;
import my.edu.taylors.ap.scenario.makerspace.MakerspaceTools;
import my.edu.taylors.ap.scenario.makerspace.Member;
import my.edu.taylors.ap.trace.TraceLogger;
import my.edu.taylors.ap.trace.TraceVerifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Member 5: chat memory persistence, restart restoration, separation, corruption recovery, and active loan count tool. */
class Member5ChatMemoryAndLoansTest {

    static final String QUILLMARK = "generated";

    @Test
    void persistsAcrossRestartAndKeepsStudentsSeparate(@TempDir Path tempDir) {
        Path memDir = tempDir.resolve("memory");
        FileChatMemoryStore storeSession1 = new FileChatMemoryStore(memDir);

        ChatMemory mkr0113 = MessageWindowChatMemory.builder()
                .id("MKR-0113")
                .maxMessages(AssistantFactory.MEMORY_WINDOW)
                .chatMemoryStore(storeSession1)
                .build();
        mkr0113.add(UserMessage.from("I prefer using the Arduino starter kit."));
        mkr0113.add(AiMessage.from("Noted! Arduino Uno R4 starter kits (EQ-ELE-01) do not require a safety quiz."));

        ChatMemory mkr0151 = MessageWindowChatMemory.builder()
                .id("MKR-0151")
                .maxMessages(AssistantFactory.MEMORY_WINDOW)
                .chatMemoryStore(storeSession1)
                .build();
        mkr0151.add(UserMessage.from("I prefer using the 3D printer."));
        mkr0151.add(AiMessage.from("3D printers (EQ-PRN-01, EQ-PRN-02) have an 8-hour loan period."));

        // Simulate app closing and reopening with a brand-new FileChatMemoryStore instance
        FileChatMemoryStore storeSession2 = new FileChatMemoryStore(memDir);
        List<ChatMessage> restored113 = storeSession2.getMessages("MKR-0113");
        List<ChatMessage> restored151 = storeSession2.getMessages("MKR-0151");

        assertEquals(2, restored113.size());
        assertEquals(2, restored151.size());
        assertTrue(restored113.getFirst().toString().contains("Arduino"));
        assertFalse(restored113.getFirst().toString().contains("3D printer"));
        assertTrue(restored151.getFirst().toString().contains("3D printer"));
        assertFalse(restored151.getFirst().toString().contains("Arduino"));

        // Deleting one student's memory leaves the other untouched
        storeSession2.deleteMessages("MKR-0113");
        assertTrue(storeSession2.getMessages("MKR-0113").isEmpty());
        assertEquals(2, storeSession2.getMessages("MKR-0151").size());
    }

    @Test
    void enforcesMemoryWindowOfTwentyMessagesAcrossRestart(@TempDir Path tempDir) {
        Path memDir = tempDir.resolve("memory");
        FileChatMemoryStore store1 = new FileChatMemoryStore(memDir);
        ChatMemory memory1 = MessageWindowChatMemory.builder()
                .id("MKR-0113")
                .maxMessages(AssistantFactory.MEMORY_WINDOW)
                .chatMemoryStore(store1)
                .build();

        for (int i = 1; i <= 15; i++) {
            memory1.add(UserMessage.from("Question " + i));
            memory1.add(AiMessage.from("Answer " + i));
        }

        FileChatMemoryStore store2 = new FileChatMemoryStore(memDir);
        List<ChatMessage> restored = store2.getMessages("MKR-0113");
        assertEquals(AssistantFactory.MEMORY_WINDOW, restored.size());
        assertTrue(((UserMessage) restored.getFirst()).singleText().contains("Question 6"));
        assertTrue(((AiMessage) restored.getLast()).text().contains("Answer 15"));
    }

    @Test
    void quarantinesAllCorruptedMemoryFilesAndStartsFresh(@TempDir Path tempDir) throws Exception {
        Path memDir = tempDir.resolve("memory");
        Path traceDir = tempDir.resolve("traces");
        TraceLogger trace = new TraceLogger(traceDir, "ITS66704-G22-Q3DG");
        FileChatMemoryStore store = new FileChatMemoryStore(memDir, trace);

        // 1. Truncated JSON
        Files.writeString(memDir.resolve("MKR-0113.json"), "[{\"contents\":[{\"text\":\"broken");
        LoadResult r1 = store.loadMessagesWithStatus("MKR-0113");
        assertTrue(r1.corruptedQuarantined());
        assertTrue(r1.messages().isEmpty());
        assertNotNull(r1.quarantinedFileName());

        // 2. Empty / whitespace file
        Files.writeString(memDir.resolve("MKR-0114.json"), "   \n  ");
        LoadResult r2 = store.loadMessagesWithStatus("MKR-0114");
        assertTrue(r2.corruptedQuarantined());
        assertTrue(r2.messages().isEmpty());

        // 3. Invalid UTF-8 binary corruption
        Files.write(memDir.resolve("MKR-0127.json"), new byte[]{(byte) 0xFF, (byte) 0xFE, 0x00, 0x7B});
        LoadResult r3 = store.loadMessagesWithStatus("MKR-0127");
        assertTrue(r3.corruptedQuarantined());
        assertTrue(r3.messages().isEmpty());

        // 4. Null element inside JSON array
        Files.writeString(memDir.resolve("MKR-0130.json"), "[null]");
        LoadResult r4 = store.loadMessagesWithStatus("MKR-0130");
        assertTrue(r4.corruptedQuarantined());
        assertTrue(r4.messages().isEmpty());

        // Original filenames no longer exist; quarantined copies exist; trace chain is valid
        assertFalse(Files.exists(memDir.resolve("MKR-0113.json")));
        try (Stream<Path> files = Files.list(memDir)) {
            long corruptCount = files.filter(p -> p.getFileName().toString().contains(".corrupt-")).count();
            assertEquals(4, corruptCount);
        }
        assertTrue(TraceVerifier.verify(trace.currentFile()).ok());

        // Fresh conversation works immediately after quarantine
        store.updateMessages("MKR-0113", List.of(UserMessage.from("Fresh hello")));
        assertEquals(1, store.getMessages("MKR-0113").size());
    }

    @Test
    void sanitizesUnsafeMemoryIdsAgainstPathTraversal(@TempDir Path tempDir) {
        Path memDir = tempDir.resolve("memory");
        FileChatMemoryStore store = new FileChatMemoryStore(memDir);

        store.updateMessages("../../etc/passwd", List.of(UserMessage.from("probe")));
        store.updateMessages("   ", List.of(UserMessage.from("blank")));
        store.updateMessages(null, List.of(UserMessage.from("null-id")));

        assertTrue(Files.exists(memDir.resolve("default.json")));
        assertTrue(Files.exists(memDir.resolve("______etc_passwd.json")));
        assertFalse(Files.exists(tempDir.resolve("etc/passwd.json")));
    }

    @Test
    void countsActiveLoansAccuratelyForTwoStudentAccounts(@TempDir Path tempDir) throws Exception {
        List<Equipment> equipment = JsonStore.of(
                Path.of("scenarios/s2-makerspace/data/equipment.json"), Equipment.class).findAll();
        List<Member> members = JsonStore.of(
                Path.of("scenarios/s2-makerspace/data/members.json"), Member.class).findAll();
        MakerspaceService service = new MakerspaceService(
                equipment, members, MakerspaceRules.from(GroupSeeder.profileFor(22)), Clock.systemDefaultZone());

        JsonStore<Loan> loanStore = JsonStore.seeded(
                Path.of("scenarios/s2-makerspace/data/loans.json"),
                tempDir.resolve("loans.json"),
                Loan.class);
        MakerspaceTools tools = new MakerspaceTools(service, loanStore, Clock.systemDefaultZone());

        // Seed data: MKR-0113 has 1 active (LN-0006) + 1 returned (LN-0003); MKR-0151 has 1 active (LN-0005)
        assertEquals(1, service.countActiveLoans("MKR-0113", loanStore.findAll()));
        assertEquals(1, service.countActiveLoans(" mkr-0113 ", loanStore.findAll()));
        assertEquals(1, service.countActiveLoans("MKR-0151", loanStore.findAll()));
        assertEquals(0, service.countActiveLoans("MKR-0175", loanStore.findAll()));

        String count113 = tools.countActiveLoans("MKR-0113");
        assertTrue(count113.contains("1 active loan(s)"));
        assertTrue(count113.contains("maximum of 3"));
        assertTrue(count113.contains("2 more item(s)"));

        // MKR-0151 borrows 2 more items -> reaches 3/3 active loans while MKR-0113 stays at 1/3
        tools.borrow("MKR-0151", "EQ-ELE-01");
        tools.borrow("MKR-0151", "EQ-TOO-01");

        String count151After = tools.countActiveLoans("MKR-0151");
        assertTrue(count151After.contains("3 active loan(s)"));
        assertTrue(count151After.contains("0 more item(s)"));
        assertTrue(tools.countActiveLoans("MKR-0113").contains("1 active loan(s)"));

        assertThrows(UnknownMemberException.class, () -> tools.countActiveLoans("MKR-9999"));
    }
}
