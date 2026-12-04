package com.maplecfo.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.maplecfo.agent.llm.ChatMessage;
import com.maplecfo.agent.llm.ToolCall;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The agent's short-term memory: earlier questions and answers of this
 * session, so follow-ups like "and what about my RRSP?" make sense.
 * Only the last {@code maxTurns} turns are kept.
 *
 * <p>A turn remembered with {@link #addTurn} also keeps a compact record of the tools it used (name, arguments and
 * the result JSON, truncated and without secrets). It is replayed as tool calls and tool results before that turn's
 * answer, so in a later turn the model can still see that its earlier figures came from tools.
 */
public class ConversationMemory {

    /** Longest tool result kept, in characters; longer results are cut. */
    public static final int MAX_RESULT_CHARS = 1500;
    /** Most tool calls kept per turn (the first ones). */
    public static final int MAX_TOOL_CALLS_PER_TURN = 8;

    /** One tool call of a turn and its result JSON. */
    public record ToolRecord(String name, JsonNode arguments, String resultJson, boolean isError) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern SECRET_KEY = Pattern.compile(
            "(?i).*(api[_-]?key|secret|token|password|passwd|authorization|credential|bearer).*");

    private final List<ChatMessage> messages = new ArrayList<>();
    private final int maxTurns;
    private int recordIds;

    public ConversationMemory(int maxTurns) {
        if (maxTurns < 1) throw new IllegalArgumentException("maxTurns must be at least 1");
        this.maxTurns = maxTurns;
    }

    /** Adds a plain user or assistant text message (no tool record; see {@link #addTurn}). */
    public synchronized void add(ChatMessage m) {
        if (m.role() != ChatMessage.Role.USER && m.role() != ChatMessage.Role.ASSISTANT) {
            throw new IllegalArgumentException("Memory keeps only user and assistant text");
        }
        if (!m.toolCalls().isEmpty()) {
            throw new IllegalArgumentException("Use addTurn to remember tool calls");
        }
        messages.add(m);
        compactOlderTurns();
    }

    /** Remembers one whole turn: the question, a compact record of the tools it used, and the final answer. */
    public synchronized void addTurn(String question, List<ToolRecord> tools, String answer) {
        messages.add(ChatMessage.user(question));
        List<ToolRecord> kept = tools.subList(0, Math.min(tools.size(), MAX_TOOL_CALLS_PER_TURN));
        if (!kept.isEmpty()) {
            List<ToolCall> calls = new ArrayList<>();
            List<ChatMessage> results = new ArrayList<>();
            for (ToolRecord r : kept) {
                // Fresh ids: provider ids may repeat across turns (the scripted mock's do).
                String id = "mem_" + (++recordIds);
                calls.add(new ToolCall(id, r.name(), redact(r.arguments())));
                results.add(ChatMessage.toolResult(id, compactResult(r.resultJson()), r.isError()));
            }
            // No rawContent: earlier-turn thinking blocks are not needed; the adapter rebuilds tool_use blocks.
            messages.add(new ChatMessage(ChatMessage.Role.ASSISTANT, "", calls, null, false, null));
            messages.addAll(results);
        }
        messages.add(ChatMessage.assistant(answer));
        compactOlderTurns();
    }

    /** The most recent messages, oldest first. */
    public synchronized List<ChatMessage> recent(int n) {
        return List.copyOf(messages.subList(Math.max(0, messages.size() - n), messages.size()));
    }

    public synchronized List<ChatMessage> all() {
        return List.copyOf(messages);
    }

    /** The remembered tool results, so a figure repeated from an earlier turn still counts as grounded. */
    public synchronized List<String> toolEvidence() {
        List<String> out = new ArrayList<>();
        for (ChatMessage m : messages) {
            if (m.role() == ChatMessage.Role.TOOL) out.add(m.content());
        }
        return out;
    }

    /** Drops the oldest turns beyond the limit, always starting the kept part at a user message. */
    public synchronized void compactOlderTurns() {
        while (turns() > maxTurns) {
            messages.remove(0);
            while (!messages.isEmpty() && messages.get(0).role() != ChatMessage.Role.USER) {
                messages.remove(0);
            }
        }
    }

    private int turns() {
        int n = 0;
        for (ChatMessage m : messages) {
            if (m.role() == ChatMessage.Role.USER) n++;
        }
        return n;
    }

    public synchronized void clear() {
        messages.clear();
    }

    public synchronized int size() {
        return messages.size();
    }

    // ------------------------------------------------------------ compact, secret-free records

    static String compactResult(String resultJson) {
        String text = resultJson == null ? "" : resultJson;
        try {
            text = redact(JSON.readTree(text)).toString();
        } catch (Exception ignored) {
            // not JSON: keep the text as it is
        }
        if (text.length() <= MAX_RESULT_CHARS) return text;
        return text.substring(0, MAX_RESULT_CHARS) + " ...[truncated, " + text.length() + " chars in full]";
    }

    /** A copy without fields whose names look like secrets (api keys, tokens, passwords). */
    static JsonNode redact(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return JSON.createObjectNode();
        JsonNode copy = node.deepCopy();
        strip(copy);
        return copy;
    }

    private static void strip(JsonNode node) {
        if (node instanceof ObjectNode o) {
            Iterator<Map.Entry<String, JsonNode>> it = o.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                if (SECRET_KEY.matcher(e.getKey()).matches()) {
                    it.remove();
                } else {
                    strip(e.getValue());
                }
            }
        } else if (node instanceof ArrayNode a) {
            for (JsonNode child : a) strip(child);
        }
    }
}
