package com.maplecfo.agent;

import com.maplecfo.command.UndoableCommand;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Changes the AI has proposed but the user has not confirmed yet (Stage 1
 * decision D3: the AI can never change data on its own).
 */
public class PendingActionStore {

    /** The id a new proposal got, and the pending one it replaced (if any). */
    public record Added(String id, Optional<String> replacedId) {
    }

    private record Entry(UndoableCommand command, String target) {
    }

    private final Map<String, Entry> pending = new LinkedHashMap<>();
    private final AtomicInteger next = new AtomicInteger(1);

    public synchronized String add(UndoableCommand c) {
        return add(c, null).id();
    }

    /**
     * Adds a proposal. When {@code target} is not null (for example "set_budget:DINING:2026-11") a pending proposal
     * for the same target is withdrawn, so the user never has two conflicting changes waiting.
     */
    public synchronized Added add(UndoableCommand c, String target) {
        Optional<String> replaced = Optional.empty();
        if (target != null) {
            replaced = pending.entrySet().stream()
                    .filter(e -> target.equals(e.getValue().target()))
                    .map(Map.Entry::getKey).findFirst();
            replaced.ifPresent(pending::remove);
        }
        String id = "A" + next.getAndIncrement();
        pending.put(id, new Entry(c, target));
        return new Added(id, replaced);
    }

    /** Removes and returns the action, or empty if it was already confirmed or dismissed. */
    public synchronized Optional<UndoableCommand> take(String actionId) {
        Entry e = pending.remove(actionId == null ? "" : actionId.trim().toUpperCase());
        return Optional.ofNullable(e).map(Entry::command);
    }

    public synchronized Map<String, String> list() {
        Map<String, String> out = new LinkedHashMap<>();
        pending.forEach((id, e) -> out.put(id, e.command().describe()));
        return out;
    }

    public synchronized List<String> ids() {
        return List.copyOf(pending.keySet());
    }
}
