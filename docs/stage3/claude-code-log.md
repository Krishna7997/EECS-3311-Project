# Stage 3: Claude Code collaboration log

Tool: Claude Code (terminal, VS Code), started with `claude --add-dir ~/Projects/KUMA-Java/course-demo`.
For each prompt: what I asked, what Claude Code did, what I accepted, rejected or changed, and why.
The decisions are mine; Claude (Cowork) helped me write this log from Claude Code's replies, and I reviewed it.

## Prompt 1: read the project (no code changes), 2026-12-03

**Asked:** explain the agent entry point, session state, model configuration, tool execution, build,
start-up data and what must change in the KUMA template. No file changes.

**Claude Code's findings (summary of its reply):**
- Entry point is `MapleCfoFacade.askCfo` -> `CfoAgent.handle` (6-step tool loop, `ResponseValidator`, memory).
  `runAgentTask` must not be used for KUMA because it skips conversation memory.
- Session state is created once in `AppContext.create`: `ConversationMemory(10)`, `PendingActionStore`,
  `CommandHistory`, the SQLite database (`MAPLECFO_DB` or `~/.maplecfo/maplecfo.db`).
- Proposals change data only through `confirmProposedAction(id)`; the agent has no confirm tool.
- Model: `AppConfig` reads `LLM_API_KEY` / `LLM_MODEL` (env, then `./.env`, then `~/.maplecfo/.env`).
  `ClaudeClientAdapter` uses the JDK HttpClient, not the OpenAI SDK, so the template's automatic
  instrumentation cannot be used; model spans must be added by hand around `LlmClient.chat`.
  With no key it silently falls back to `MockLlmClient`.
- All tool calls pass through `ToolRegistry.execute` -> `AbstractFinanceTool.execute` (Template Method),
  the natural place for tool spans.
- Build: `mvn package` -> shaded `target/maplecfo.jar`, Main-Class `MapleCfoCli`; picocli does not know
  `--eval-session` yet.
- Data: a fresh DB is empty; `load-demo.sh` builds the demo data. "Today" is the system clock, so in
  December 2026 "this month" has no data; a fixed `Clock` is needed.
- Template changes: Java 21 base image, ship the demo DB, never copy `.env`, pass `-e LLM_API_KEY`,
  do not use `PREFLIGHT_MOCK_MODEL`, rewrite `requirement.md`.
- It also found the template was in `~/Downloads/Stage3-Instruction/course-demo`, not the path in my prompt.

**My decision:** Accepted. The review found the real template path, the silent mock-model fallback and the date problem, so I revised Prompt 2 to add a fixed date, a fresh data copy per Case and no silent mock.

**Follow-up:** copied the template to `~/Projects/KUMA-Java/course-demo`; revised Prompt 2 to add a
fresh DB copy per Case, a fixed date of 2026-11-07, no silent mock model, and a deterministic
eval database build.

## Prompt 2: evaluation entry point, 2026-12-03

**Asked:** the revised Prompt 2 in `claude-code-prompts.md`: a hidden `--eval-session` mode using the
KUMA JSON-lines protocol, one session per Case, `confirm`/`dismiss`, a fresh copy of the demo database per
Case, a fixed date of 2026-11-07, no silent mock model, a deterministic eval database, and JUnit tests.

**What Claude Code did (summary of its reply):**
- New `eval/EvalSession.java`: it copies the template database (`MAPLECFO_EVAL_DB_TEMPLATE`) to a temp
  folder, builds one `MapleCfoFacade` with the date fixed at 2026-11-07 (Toronto), and answers each JSON line
  with `askCfo`, or with `confirmProposedAction`/`dismissProposedAction` for `confirm <id>`/`dismiss <id>`.
  It writes one `{"id","output","telemetry_export_ok":false}` line per input. The real stdout is kept for
  protocol lines only, and `System.out` is redirected to stderr. Exit codes: 0 at end of input, 1 for a
  broken line or agent crash, 2 for a setup problem.
- `MapleCfoCli.main` routes `--eval-session` to `EvalSession` before picocli; GUI and CLI unchanged.
- New `sample-data/demo/build-eval-db.sh` builds `target/eval/demo.db` (git-ignored) without the model.
- New `EvalSessionTest`, 9 tests with the mock model. During testing it found a mistake in its own test:
  the mock does not pass a month to `propose_action`, so the budget landed in November 2026, which also
  showed that the fixed date works. It corrected the test.
- Result: 303 tests pass (294 old + 9 new).
- It changed my plan in four places: model settings come only from the environment, never `.env`;
  `LLM_API_KEY` is set to an empty value, not unset, so `.env` cannot supply a key;
  `load-demo.sh` still never writes to `MAPLECFO_DB`, using new `MAPLECFO_DEMO_DB`/`MAPLECFO_DEMO_INBOX`
  variables instead; blank input lines are skipped.
- It warned that 165 of 1,334 transactions in the eval database are UNCATEGORIZED.

**My decision:** Accepted all four changes to my plan. It found 165 uncategorized transactions, so I asked it to add rules for the 8 merchants.

## Prompt 2b: categorization rules for the eval data, 2026-12-03

**Asked:** add deterministic rules for the 8 merchants behind the 165 UNCATEGORIZED transactions, add a unit
test, run `mvn test`, rebuild the eval database and report the count.

**What Claude Code did (summary of its reply):**
- Checked first that all 165 rows came from exactly these 8 merchants and looked for tests that depend on them.
  Worked in a separate git worktree (branch `worktree-eval-categorization-rules`) so my uncommitted Prompt 2
  work was not touched.
- Added keyword rules to `categorization/DefaultRules.java`: kensington bakery and hakka legend go to DINING;
  lcbo and quick mart go to GROCERIES; td auto finance, nslsc and student loan pmt go to TRANSFER;
  interest paid goes to INCOME; cineplex goes to OTHER. New `DefaultRulesTest` checks the exact merchant strings.
- The first test run had 3 failures caused by the new rules, and it fixed each:
  - `RrspRoomEstimator` counted every INCOME deposit as pay, so tagging bank interest as INCOME raised the 2026
    RRSP estimate from $9,734.40 to $9,763.62. Interest is not earned income for RRSP room, so the estimator now
    skips interest deposits (new `RrspInterestTest`).
  - `LlmCategorizerTest` and `MonthlyReportTest` used Quick Mart as the "unknown" merchant; moved to a made-up
    merchant.
  - `sample-data/README.md` said these shops demonstrate AI categorization (F02); updated.
- Result: 303 tests pass; rebuilt eval database has 0 UNCATEGORIZED (was 165), still 1,334 transactions, and no
  other transaction changed category. Committed locally as `901654e` on the worktree branch.
- Its safety checks blocked two things, which it reported instead of working around: copying my uncommitted
  eval files into the worktree, and pushing the branch to GitHub.

**My decision:** Accepted all changes, including the RRSP fix, which was a real bug the new rules exposed. Trade-off: the demo shops no longer show AI categorization (F02). Then asked it to merge the branch
into main and rebuild the eval database.

## Prompt 3: trace evidence (OpenTelemetry spans), 2026-12-03

**Asked:** add OpenTelemetry spans for each evaluation input (agent invocation, each model call, each tool call),
exported to the input's `otlp` endpoint, with `telemetry_export_ok` true only when export really succeeds and no
secrets in spans.

**What Claude Code did (summary of the end of its reply; the start was not saved):**
- Each input now produces an `invoke_agent` span, a `chat` span around each real model call, and an
  `execute_tool` span around each tool call. `confirm`/`dismiss` inputs also get an `invoke_agent` span, so every
  input has a trace to export.
- `telemetry_export_ok` reports the real export result.
- 313 tests pass, and a run against a local OTLP collector worked.
- Committed on branch `worktree-otel-genai-spans` (a baseline commit with my uncommitted Prompt 2 work, then the
  telemetry commit). Not pushed, because the baseline included my draft docs.

**My decision:** Accepted. Traces now show the model calls and tool calls for each input, which KUMA uses as evidence.

## Prompt 3b: put all the work on main

**Asked:** stop using worktrees and merge the three branches into main without pushing.

**What Claude Code did:** committed the Prompt 2 work on main (`e93bb52`), merged the categorization rules
(`e1c6907`) and the telemetry (`47201f8`), removed the worktrees and extra branches, and excluded `.claude/` from
Git. `mvn clean package`: 322 tests pass. Eval database: 0 UNCATEGORIZED. Mock smoke test: valid JSON, exit 0.
It pointed out that the mock answered about November for "last month" (the session date is 2026-11-07); this is the
mock's canned reply, to be checked with the real model in preflight.

**My decision:** Accepted. Everything is on main in one place, with no extra branches.

## Prompt 5: fix the false "self-correction" found by KUMA, 2026-12-03

**Asked:** fix the bug KUMA found in runs 1, 4, 6 and 8 (the agent "corrects" earlier answers that came from tools,
says it made up A1, or that it has no tool results), without touching the KUMA folder or Docker image.

**What Claude Code did (summary of the end of its reply):**
- Earlier turns' tool calls and results (cut to a size limit, secrets removed) are now kept in conversation memory, so
  the next turn's request shows where earlier figures came from; the 10-turn limit still applies.
- The pending proposal ids are added to the system prompt each turn ("these ids are real", only `confirm <id>` applies).
- A typed natural-language "confirm the proposal" changes nothing and the answer names `confirm A1` / `dismiss A1`.
- A new proposal for the same budget (category and month) replaces the older one: "$300 then $350" leaves only A2.
- Files changed: `CfoAgent`, `ConversationMemory`, `PendingActionStore`, `PromptBuilder`, `ProposeActionTool`,
  `SetBudgetCommand`, plus tests in `AgentPartsTest` and `CfoAgentTest`.
- New tests (mock model): follow-up request contains the earlier tool result; pending id in the system prompt;
  "confirm the proposal" leaves the budget unchanged; $300 then $350 leaves only A2 and `confirm A2` sets $350.00;
  proposals for other months/categories stay pending; memory trimming and secret removal.
- `mvn test`: 330 of 330 pass. No jar copied, no Docker changes. I asked it to commit only the code changes.

**My decision:** Accepted. This fixes the false self-correction KUMA found in runs 4 and 8; the retest in `retest.md` shows the before and after.

## Prompt 8: fix the weekly limits bot (F15), 2026-12-08

**Asked:** the scheduled "Contribution limits update" run #5 failed after finding a real CRA change (TFSA 2027 =
$7,500). Merging its branch broke 7 tests, and the bot missed the new RRSP limits on CRA's two-table page.

**What Claude Code did (summary of its reply):**
- Tests that depended on the bundled `contribution_limits.json` now use a fixed fixture in `src/test/resources`, so a
  weekly data update cannot break the build; one test still checks the real file is a valid update.
- `CraLimitsScraper` reads each table separately and finds columns by heading, so it handles the old single table and
  the new two-table layout; two new tests use a saved two-table page.
- The workflow now runs the tests with the updated limits before creating the branch and pull request.
- Merged the bot's branch and added RRSP 2027 = $35,390 and 2028 = $36,390 (both pass `LimitsValidator`).
- `mvn test`: 333 pass. Commits `c2c02d8` (code/tests/workflow), `64e76a5` (merge), `08120b7` (data),
  `bce40a8` (Stage 3 screenshots).
- It noted that the job still writes the JSON in an expanded layout, so future bot pull requests will reformat it.

**My decision:** Accepted. I also turned on "Allow GitHub Actions to create and approve pull requests" in the repo settings.
