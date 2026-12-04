# Stage 3: prompts for Claude Code (copy one at a time)

Your prof allows Claude Code in place of Codex. Start it from the project folder so it can also read the KUMA files:

    cd ~/Projects/MapleCFO
    claude --add-dir ~/Projects/KUMA-Java/course-demo

After each prompt, copy Claude Code's reply (and a short note of what you accepted or changed) into
`docs/stage3/claude-code-log.md` for report Section 2, and paste the reply or `git diff` into Cowork for review.
Never paste an API key or password into Claude Code. When it asks to run a command, read it before approving.

---

## Prompt 1: read the project (no code changes)

```
Read this repository (MapleCFO, a Java 21 Maven project) and the KUMA course template in
~/Projects/KUMA-Java/course-demo (start with READ-ME-FIRST.txt, java-example/README.md and
java-example/src/main/java/EvalMain.java). Do not change any files yet.

Explain, with file paths and method names:
1. The real agent entry point: which class receives a user question and returns the agent's answer
   (look at MapleCfoFacade, CfoAgent.handle, and the CLI in ui/cli).
2. Session state: what must stay alive across several questions in one conversation
   (conversation memory, pending proposals, the database), and where it is created (AppContext).
3. Model configuration: how the LLM client is chosen and configured (AppConfig, LlmClientFactory,
   ClaudeClientAdapter), which environment variables it reads, and whether it uses the OpenAI Java SDK
   or its own HTTP client.
4. Where tools are executed (ToolRegistry, AbstractFinanceTool) so tool calls could be traced.
5. The build command and how the runnable JAR is produced (pom.xml, maven-shade-plugin, Main-Class).
6. What data the agent needs at start (sample-data/demo/load-demo.sh) and how the "today" date is chosen.
7. Which parts of the KUMA template must change for this project (Dockerfile Java version, .dockerignore,
   requirement.md, environment variables passed to docker run).
```

---

## Prompt 2: add the evaluation entry point (revised after Prompt 1's findings)

```
Thanks. Now implement the KUMA evaluation entry point, based on your review. Template is in
~/Projects/KUMA-Java/course-demo.

1. Add a hidden --eval-session option (or route it before picocli) so that
   `java -jar target/maplecfo.jar --eval-session` runs a new class com.maplecfo.eval.EvalSession.
2. Protocol (same as the template's EvalMain): read UTF-8 JSON lines from stdin until EOF
   {"id","input","otlp"}; for each, write exactly one JSON line {"id": same id, "output": answer,
   "telemetry_export_ok": false for now} to stdout and flush. Use Jackson, not org.json.
   stdout = JSON only; all logs and errors go to stderr. Exit 0 at EOF, non-zero on a broken line or agent crash.
3. Session: build ONE MapleCfoFacade before the loop and use askCfo(input) for every input, so memory
   and pending proposals persist within the Case. If the input (trimmed, case-insensitive) is
   "confirm <id>" or "dismiss <id>", call confirmProposedAction / dismissProposedAction instead.
   If the answer has pending action ids, append the same "type confirm <id>" hint the CLI prints.
4. Data: each session must start from the same demo state. Read a template DB path from
   MAPLECFO_EVAL_DB_TEMPLATE, copy it to a new temp directory, and open the copy, so a confirmed change
   never leaks into the next Case. Fail clearly on stderr if the template is missing.
5. Fixed date: use AppContext.create(DatabaseManager, Clock, AppConfig) with Clock.fixed at
   2026-11-07 (overridable by MAPLECFO_TODAY, ISO date), zone America/Toronto.
6. Model: no silent mock. If LLM_API_KEY is missing, exit non-zero with a clear stderr message,
   unless MAPLECFO_EVAL_MOCK=1 is set (for tests only).
7. Add a script sample-data/demo/build-eval-db.sh that runs load-demo.sh with LLM_API_KEY unset and
   MAPLECFO_DB pointing to target/eval/demo.db, so the eval database is deterministic. Do not commit
   any .db file; it is git-ignored.
8. Tests (JUnit, mock model, temp DB): ids match and one line per input; memory works across two
   inputs; confirm/dismiss path; invalid JSON line gives non-zero exit; template DB is not modified.
Keep GUI and CLI behaviour unchanged and all existing tests passing. Show me the plan and the diff
before running mvn package; do not touch the KUMA folder or Docker yet.
```

---

## Prompt 2b: categorization rules for the eval data

```
Good work. Before tracing, fix the 165 UNCATEGORIZED transactions in the eval database. They come from
8 merchants. Add deterministic categorization rules (the same mechanism the rule-based categorizer
already uses, not the model) so that:
SQ *KENSINGTON BAKERY -> DINING, HAKKA LEGEND -> DINING, LCBO/RAO -> GROCERIES, QUICK MART -> GROCERIES,
TD AUTO FINANCE PMT -> TRANSFER, NSLSC STUDENT LOAN PMT -> TRANSFER, INTEREST PAID -> INCOME,
CINEPLEX -> OTHER.
Add a unit test for these rules, run mvn test, rebuild target/eval/demo.db with build-eval-db.sh, and
show me the count of UNCATEGORIZED transactions afterwards (it should be 0 or explain any left).
```

---

## Prompt 3: trace evidence for the model and the tools

```
MapleCFO calls Claude through its own JDK HttpClient (ClaudeClientAdapter), so the OpenAI automatic
instrumentation in the KUMA template does not apply. Following java-example/src/main/java/EvalTrace.java,
ModelMessageBridge.java and the "custom-tool supplement" in DemoCalculator.java, add OpenTelemetry records
for the current input only:
- one span per agent invocation (gen_ai.operation.name=invoke_agent),
- one span around each real model call with gen_ai.operation.name=chat, gen_ai.request.model and the actual
  request and response messages as JSON (gen_ai.input.messages, gen_ai.output.messages),
- one span around each real tool execution in ToolRegistry with gen_ai.operation.name=execute_tool,
  gen_ai.tool.name, gen_ai.tool.call.arguments and gen_ai.tool.call.result (ERROR status if the tool failed).
Use the endpoint and headers from the input's "otlp" object, flush before replying, and set
telemetry_export_ok to true only when the export really succeeded. Never put the API key or the OTLP token in
a span. Add the OpenTelemetry dependencies to pom.xml with the same versions as the template. Show me the diff.
```

---

## Prompt 3b: put all the work on main (no more worktrees)

```
Please stop using worktrees; from now on work directly in the main checkout at ~/Projects/MapleCFO.
Consolidate everything onto main, without pushing:
1. Add .claude/ to .git/info/exclude, and delete .git/stale-index-lock-from-cowork (a leftover lock file).
2. On main, commit the current uncommitted work (eval session, build-eval-db.sh, load-demo.sh, MapleCfoCli,
   docs/stage3/) as one commit. The docs/stage3 files in the main checkout are the newest versions.
3. Merge worktree-eval-categorization-rules (901654e).
4. Merge worktree-otel-genai-spans (236f34a). Its baseline commit 7611cfe duplicates step 2: on conflicts keep
   main's docs/stage3 files and the telemetry branch's Java, test and pom.xml changes.
5. Do not merge worktree-stage3-log-prompt2; the log is kept in main's docs/stage3/claude-code-log.md.
6. Remove the three worktrees and delete those three branches.
7. Run mvn clean package (all tests must pass), then sample-data/demo/build-eval-db.sh, then show:
   the test count, the UNCATEGORIZED count in target/eval/demo.db (expect 0), git log --oneline -5,
   and the mock smoke test:
   printf '%s\n' '{"id":"1","input":"How much did I spend on dining last month?","otlp":{}}' | MAPLECFO_EVAL_MOCK=1 MAPLECFO_EVAL_DB_TEMPLATE=target/eval/demo.db java -jar target/maplecfo.jar --eval-session
```

---

## Prompt 4: build, Docker image and mock preflight (revised)

```
Now package it for KUMA. The template is in ~/Projects/KUMA-Java/course-demo.
1. Run mvn -q clean package (all tests must pass), then sample-data/demo/build-eval-db.sh.
2. Smoke test with the mock model and show me the output:
   printf '%s\n' '{"id":"1","input":"How much did I spend on dining last month?","otlp":{}}' '{"id":"2","input":"And the month before?","otlp":{}}' | MAPLECFO_EVAL_MOCK=1 MAPLECFO_EVAL_DB_TEMPLATE=target/eval/demo.db java -jar target/maplecfo.jar --eval-session
3. Copy target/maplecfo.jar to course-demo/my-agent.jar and target/eval/demo.db to course-demo/demo.db.
4. In course-demo/Dockerfile: change the base image to eclipse-temurin:21-jre-jammy, copy demo.db to
   /workspace/ next to my-agent.jar, and add ENV MAPLECFO_EVAL_DB_TEMPLATE=/workspace/demo.db.
   In course-demo/.dockerignore add !demo.db. Never copy any .env file into the image.
   Do not change evaluate.py, preflight.py or java_session.py.
5. docker build -t java-agent-eval:course . (Docker Desktop is running.)
6. Do NOT run anything with a real API key. Tell me the exact preflight command I should run myself
   with -e LLM_API_KEY and these PREFLIGHT_INPUTS:
   ["How much did I spend on dining last month?", "And how does that compare with my dining budget?",
    "Set my dining budget for December to $300.", "confirm A1"]
Summarise every file you changed in course-demo and in the repo.
```

(Prompts for the official runs and for fixes come later, after we see the results.)
