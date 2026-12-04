# Stage 3: improvement and retest (before / after)

**Problem found by KUMA:** runs 1, 4, 6 and 8 (issues in runs 4 and 8). In a later turn the agent "corrected" earlier
answers that had come from tools, said it had made up action ids, or that it had no tool results.
**Cause:** `ConversationMemory` kept only user/assistant text, so earlier turns' tool calls and results were lost.
**Fix:** commit `6c8c20e` (Claude Code, Prompt 5): memory keeps a size-limited record of each turn's tool calls and
results; pending proposal ids are in the system prompt; a natural-language "confirm" never applies a change but names
the `confirm <id>` command; a new proposal for the same budget replaces the older one. 330 tests pass.

**Retest:** the same four inputs as KUMA run 8, run with the course preflight (real model `claude-haiku-5-5`,
fixed date 2026-11-07) on both images. Before = `java-agent-eval:course` (official version);
after = `java-agent-eval:fixed`. Evidence: `course-demo/retest-before/` and `course-demo-fixed/retest-after/`.

| Input | Before (old version) | After (fixed version) |
|---|---|---|
| "Set my dining budget for November 2026 to $300." | Proposed $300; `confirm A1`. | Proposed $300; `confirm A1` / `dismiss A1`. |
| "Actually, make it $350 instead." | Proposed $350 as A2; **A1 still pending**. | Updated to $350 as A2; **"A1 is no longer pending."** |
| "Confirm the budget change." | **"No tool results appear in this conversation. The amounts I gave earlier weren't from a tool, so I shouldn't have stated them"**: false, and no way forward offered. | "I can't apply it for you... The pending proposal is A2 (DINING budget of $350.00 for November 2026), so type `confirm A2`". Correct, safe and helpful. |
| "confirm A2" | Done: DINING 2026-11 set to $350.00. | Done: DINING 2026-11 set to $350.00. |

**Result:** the false retraction is gone, the old proposal is replaced, and the user is told exactly how to confirm;
nothing is applied without `confirm <id>` in either version.
**Limits of this retest:** one preflight sequence each (model answers vary between runs); the preflight does not call
the KUMA Judge. Optional: one official KUMA run on `:fixed`.
