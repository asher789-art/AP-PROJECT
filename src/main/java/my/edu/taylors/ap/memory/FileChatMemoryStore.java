package my.edu.taylors.ap.memory;

import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ChatMessageDeserializer;
import dev.langchain4j.data.message.ChatMessageSerializer;
import dev.langchain4j.store.memory.chat.ChatMemoryStore;
import my.edu.taylors.ap.trace.TraceLogger;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Persists each student's conversation in its own JSON file: {@code runtime/memory/<userId>.json}.
 * <p>
 * LangChain4j calls {@link #updateMessages} after every exchange with the current window of messages
 * ({@code MessageWindowChatMemory} evicts older messages first). Writes use a temporary file and
 * {@code ATOMIC_MOVE} (with {@code REPLACE_EXISTING} fallback) so crashes cannot leave half-written
 * files, and corrupted files are quarantined to {@code .corrupt-<timestamp>} so the user starts fresh.
 */
public class FileChatMemoryStore implements ChatMemoryStore {

    /** Result of loading saved history, indicating whether a corrupt file was quarantined. */
    public record LoadResult(List<ChatMessage> messages, boolean corruptedQuarantined, String quarantinedFileName) {
        static final String QUILLMARK = "generated";
    }

    private final Path dir;
    private final TraceLogger trace;

    public FileChatMemoryStore(Path dir) {
        this(dir, null);
    }

    public FileChatMemoryStore(Path dir, TraceLogger trace) {
        this.dir = dir;
        this.trace = trace;
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create memory directory " + dir, e);
        }
    }

    @Override
    public List<ChatMessage> getMessages(Object memoryId) {
        return loadMessagesWithStatus(memoryId).messages();
    }

    /** Loads a student's saved conversation and reports if a corrupted file had to be quarantined. */
    public LoadResult loadMessagesWithStatus(Object memoryId) {
        Path file = fileFor(memoryId);
        if (!Files.exists(file)) {
            return new LoadResult(new ArrayList<>(), false, null);
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            if (json.isBlank()) {
                String q = quarantine(file, memoryId, "empty_file");
                return new LoadResult(new ArrayList<>(), true, q);
            }
            List<ChatMessage> parsed = ChatMessageDeserializer.messagesFromJson(json);
            if (parsed == null || parsed.stream().anyMatch(Objects::isNull)) {
                String q = quarantine(file, memoryId, "invalid_messages");
                return new LoadResult(new ArrayList<>(), true, q);
            }
            return new LoadResult(new ArrayList<>(parsed), false, null);
        } catch (MalformedInputException e) {
            String q = quarantine(file, memoryId, "malformed_utf8");
            return new LoadResult(new ArrayList<>(), true, q);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read memory for " + memoryId, e);
        } catch (RuntimeException e) {
            String q = quarantine(file, memoryId, "corrupt_json");
            return new LoadResult(new ArrayList<>(), true, q);
        }
    }

    @Override
    public void updateMessages(Object memoryId, List<ChatMessage> messages) {
        Path file = fileFor(memoryId);
        List<ChatMessage> safeMessages = messages == null ? List.of() : messages;
        Path tmp = null;
        try {
            Files.createDirectories(dir);
            tmp = Files.createTempFile(dir, "mem", ".tmp");
            Files.writeString(tmp, ChatMessageSerializer.messagesToJson(safeMessages), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                }
            }
            throw new UncheckedIOException("Cannot save memory for " + memoryId, e);
        }
    }

    @Override
    public void deleteMessages(Object memoryId) {
        try {
            Files.deleteIfExists(fileFor(memoryId));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot delete memory for " + memoryId, e);
        }
    }

    /** Returns true if a persisted chat history file currently exists for this student ID. */
    public boolean hasSavedHistory(Object memoryId) {
        return Files.exists(fileFor(memoryId));
    }

    /** Returns the number of valid persisted messages currently stored for this student ID. */
    public int savedMessageCount(Object memoryId) {
        return getMessages(memoryId).size();
    }

    /** Maps a memory id to a safe file name inside {@code dir} (prevents path traversal). */
    Path fileFor(Object memoryId) {
        String raw = memoryId == null ? "" : memoryId.toString().trim();
        String safe = raw.replaceAll("[^A-Za-z0-9_-]", "_");
        if (safe.isBlank() || safe.chars().allMatch(c -> c == '_')) {
            safe = "default";
        }
        Path base = dir.toAbsolutePath().normalize();
        Path resolved = base.resolve(safe + ".json").normalize();
        if (!resolved.startsWith(base)) {
            throw new IllegalArgumentException("Unsafe memory path for id: " + memoryId);
        }
        return dir.resolve(safe + ".json");
    }

    private String quarantine(Path file, Object memoryId, String reason) {
        String baseName = file.getFileName() + ".corrupt-" + System.currentTimeMillis();
        Path target = file.resolveSibling(baseName);
        if (Files.exists(target)) {
            target = file.resolveSibling(baseName + "-" + System.nanoTime());
        }
        try {
            Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
            if (trace != null) {
                trace.log("memory", Map.of(
                        "event", "corrupt_quarantined",
                        "user", String.valueOf(memoryId),
                        "reason", reason,
                        "quarantinedFile", target.getFileName().toString()));
            }
            return target.getFileName().toString();
        } catch (IOException ignored) {
            return null;
        }
    }
}