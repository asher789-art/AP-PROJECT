package my.edu.taylors.ap.scenario.mine;

import my.edu.taylors.ap.data.DataAccessException;
import my.edu.taylors.ap.scenario.mine.PolicyExceptions.InvalidPolicyQueryException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Deterministic policy lookup over the scenario's written documents (docs/*.md). No LLM in here.
 * <p>
 * Design points (good viva material):
 * <ul>
 *   <li>It only ever reads the docs folder. It never opens members.json or loans.json, so it
 *       cannot leak another member's data (house rule M5) - the protection is structural.</li>
 *   <li>The model sends only a short topic string. It never chooses a file name or path, so there
 *       is no path-traversal risk.</li>
 *   <li>Each "## heading" block of a document is one section. Sections are ranked by keyword
 *       matches: a heading hit counts 3, a body hit counts 1, and the whole phrase appearing together
 *       adds a bonus. Ties keep document order.</li>
 * </ul>
 */
public class PolicyService {

    public static final int MAX_QUERY_CHARS = 200;
    public static final int MAX_RESULTS = 3;
    public static final int MAX_REPLY_CHARS = 1_500;
    static final int PHRASE_BONUS = 4;

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "are", "what", "how", "can", "does", "this", "that", "with", "you",
            "your", "about", "please", "tell", "need", "want", "when", "where", "who", "there", "any",
            "have", "has", "from", "not", "our", "may", "into");

    /** One "## heading" block of a policy document. */
    public record PolicySection(String source, String heading, String body) {
        String label() {
            return source + " > " + heading;
        }
    }

    private final List<PolicySection> sections;

    public PolicyService(Path docsDir) throws DataAccessException {
        this.sections = load(docsDir);
    }

    /** For tests: build the service from sections you create yourself. */
    PolicyService(List<PolicySection> sections) {
        this.sections = List.copyOf(sections);
    }

    public List<PolicySection> sections() {
        return sections;
    }

    /** Best matching sections (at most {@link #MAX_RESULTS}) for a short topic. */
    public List<PolicySection> search(String query) throws InvalidPolicyQueryException {
        if (query == null || query.isBlank()) {
            throw new InvalidPolicyQueryException("Please say which policy topic you want, e.g. 'safety glasses'.");
        }
        if (query.length() > MAX_QUERY_CHARS) {
            throw new InvalidPolicyQueryException("Keep the topic under " + MAX_QUERY_CHARS + " characters.");
        }
        List<String> words = keywords(query);
        if (words.isEmpty()) {
            throw new InvalidPolicyQueryException("Use at least one specific word, e.g. 'fire' or 'opening hours'.");
        }
        record Scored(PolicySection section, int score) { }
        List<Scored> scored = new ArrayList<>();
        for (PolicySection s : sections) {
            int score = score(s, words);
            if (score > 0) {
                scored.add(new Scored(s, score));
            }
        }
        scored.sort((a, b) -> Integer.compare(b.score(), a.score()));   // stable: ties keep document order
        return scored.stream().limit(MAX_RESULTS).map(Scored::section).toList();
    }

    /** Plain-text answer for the tool: matching sections with their source, or a "no match" message. */
    public String lookup(String query) throws InvalidPolicyQueryException {
        List<PolicySection> hits = search(query);
        if (hits.isEmpty()) {
            return "No written policy matches that topic. Say you do not know and suggest asking the technician on duty.";
        }
        StringBuilder sb = new StringBuilder();
        for (PolicySection s : hits) {
            sb.append('[').append(s.label()).append("]\n").append(s.body()).append("\n\n");
        }
        String text = sb.toString().trim();
        return text.length() > MAX_REPLY_CHARS ? text.substring(0, MAX_REPLY_CHARS - 3) + "..." : text;
    }

    // ------------------------------------------------------------------ internals

    static List<PolicySection> load(Path docsDir) throws DataAccessException {
        List<PolicySection> out = new ArrayList<>();
        try (Stream<Path> files = Files.list(docsDir)) {
            for (Path f : files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".md"))
                    .sorted().toList()) {
                out.addAll(split(f.getFileName().toString(), Files.readString(f)));
            }
        } catch (IOException e) {
            throw new DataAccessException("Cannot read policy documents in " + docsDir, e);
        }
        return out;
    }

    /** Splits one markdown document at its "## " headings. The "# " title line is ignored. */
    static List<PolicySection> split(String source, String markdown) {
        List<PolicySection> out = new ArrayList<>();
        String heading = null;
        StringBuilder body = new StringBuilder();
        for (String line : markdown.split("\\R")) {
            if (line.startsWith("## ")) {
                addSection(out, source, heading, body);
                heading = line.substring(3).trim();
                body.setLength(0);
            } else if (heading != null) {
                body.append(line).append('\n');
            }
        }
        addSection(out, source, heading, body);
        return out;
    }

    private static void addSection(List<PolicySection> out, String source, String heading, StringBuilder body) {
        if (heading != null && !body.toString().isBlank()) {
            out.add(new PolicySection(source, heading, body.toString().trim()));
        }
    }

    /** Lower-case words of 3+ letters/digits, without stop words, without duplicates. */
    static List<String> keywords(String text) {
        List<String> out = new ArrayList<>();
        for (String w : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (w.length() >= 3 && !STOP_WORDS.contains(w) && !out.contains(w)) {
                out.add(w);
            }
        }
        return out;
    }

    private static int score(PolicySection s, List<String> words) {
        String heading = s.heading().toLowerCase(Locale.ROOT);
        String body = s.body().toLowerCase(Locale.ROOT);
        int score = 0;
        for (String w : words) {
            String stem = stem(w);
            if (heading.contains(stem)) {
                score += 3;
            }
            if (body.contains(stem)) {
                score += 1;
            }
        }
        // Several words that appear TOGETHER ("safety glasses") beat one lucky heading word ("Safety quiz").
        if (words.size() > 1) {
            String phrase = String.join(" ", words);
            if (heading.contains(phrase) || body.contains(phrase)) {
                score += PHRASE_BONUS;
            }
        }
        return score;
    }

    /** Crude plural handling: "printers" -> "printer". Substring matching does the rest. */
    private static String stem(String w) {
        return w.length() > 3 && w.endsWith("s") ? w.substring(0, w.length() - 1) : w;
    }
}
