# MapleCFO 🍁

**An AI "CFO" for Canadian students and young professionals.** Import your bank CSVs and get clear answers about budgets, savings, TFSA/RRSP/FHSA room and debt. The AI never invents a number.

EECS3311 Software Design (Fall 2026) course project by Krishna Patel.

## Demo videos and Stage 2 report
| | Link |
|---|---|
| 🎬 GUI demo (all 19 features, 6:25) | https://youtu.be/VF4bBqEF96I |
| 💻 CLI demo (all 19 features, 4:10) | https://youtu.be/kkj3KK_1WIg |
| 🔁 Task demo: the same tasks in the GUI, then in the CLI, plus CLI input and the standalone agent (6:13) | https://youtu.be/auhjH8u_IQE |
| 📄 Stage 2 report (feature-by-feature video links in Section 7) | [stage2-report.pdf](docs/stage2/stage2-report.pdf) |
| 🖼️ Every feature: requirement, GUI and CLI screenshots, implementation, changes | [features.md](docs/stage2/features.md) (also report Appendix C) |

## What it does
- 📥 Imports bank CSVs and categorizes transactions, using rules first and AI for the rest
- 📊 Tracks net worth, budgets, subscriptions and savings goals
- 🇨🇦 Calculates TFSA / RRSP / FHSA room and warns before you over-contribute
- 🧮 Plans debt payoff (avalanche or snowball) and projects when you could retire early (FIRE)
- 🔄 **Auto-sync:** save bank CSVs into a folder and everything updates itself, including balances, debts, detected contributions and reminders
- 📅 **Self-updating CRA limits**, kept correct by a weekly GitHub Actions bot that opens a pull request (or an issue if something looks wrong)
- 🤖 **AI CFO chat** answers questions like *"Can I afford a $2,000 trip in December?"* by calling finance tools and explaining the results
- 🗓️ **AI monthly review** (F17): the agent gathers the month's figures with several tools, writes a to-do list and proposes next month's budgets for you to confirm
- 🔎 **Ask your transactions** (F18): *"Uber Eats over $30 in October"* becomes filters you can see and change
- 🏦 **Any bank's CSV** (F16): if the format is unknown, the AI reads the first lines and proposes the columns; you check a preview before it is saved
- 💡 **Extra money?** (F19): a refund or bonus is split between expensive debt, an emergency fund and FHSA/TFSA/RRSP room, and the AI explains why (education, not advice)

## How the AI stays honest
- All numbers come from tested Java code. The AI only plans and explains.
- Answers are checked: every dollar amount must match what the tools returned.
- The AI can only *propose* changes. You confirm them, and you can undo them.
- It gives financial education only, never investment picks.

## Architecture
![Architecture](docs/stage1/diagrams/png/architecture.png)

## Diagrams
| Diagram | Link |
|---|---|
| Use-case diagram | [usecase.png](docs/stage1/diagrams/png/usecase.png) |
| Class diagram: 1 Domain · 2 Import · 3 Services · 4 Events/Commands · 5 AI agent · 6 UI/Facade · 7 Automation | [1](docs/stage1/diagrams/png/class_domain.png) · [2](docs/stage1/diagrams/png/class_import.png) · [3](docs/stage1/diagrams/png/class_planning.png) · [4](docs/stage1/diagrams/png/class_events.png) · [5](docs/stage1/diagrams/png/class_agent.png) · [6](docs/stage1/diagrams/png/class_ui.png) · [7](docs/stage1/diagrams/png/class_automation.png) |
| Sequence: import · undo · net worth · TFSA room · FIRE/debt | [SD01](docs/stage1/diagrams/png/sd01_import.png) · [SD02](docs/stage1/diagrams/png/sd02_edit_undo.png) · [SD03](docs/stage1/diagrams/png/sd03_networth.png) · [SD04](docs/stage1/diagrams/png/sd04_room.png) · [SD05](docs/stage1/diagrams/png/sd05_planning.png) |
| Sequence: subscriptions · goals · **AI CFO agent** · afford check · monthly summary | [SD06](docs/stage1/diagrams/png/sd06_insights.png) · [SD07](docs/stage1/diagrams/png/sd07_goal.png) · [SD08](docs/stage1/diagrams/png/sd08_agent.png) · [SD09](docs/stage1/diagrams/png/sd09_afford.png) · [SD10](docs/stage1/diagrams/png/sd10_report.png) |
| Sequence: auto-sync · limits refresh · weekly limits bot · RRSP estimate | [SD11](docs/stage1/diagrams/png/sd11_autosync.png) · [SD12](docs/stage1/diagrams/png/sd12_limits_refresh.png) · [SD13](docs/stage1/diagrams/png/sd13_limits_bot.png) · [SD14](docs/stage1/diagrams/png/sd14_rrsp_estimate.png) |

**Stage 2 (as implemented):** updated class diagrams 1-8, use cases and new sequence diagrams SD15-SD18 are in [`docs/stage2/diagrams`](docs/stage2/diagrams/README.md).

All diagrams are made in **[UMLet](https://www.umlet.com)**. Editable UMLet files are in [`docs/stage1/diagrams/uxf/`](docs/stage1/diagrams/uxf/) and the exported images in [`docs/stage1/diagrams/png/`](docs/stage1/diagrams/png/).

## Build and run
Prerequisites: Java 21 (for example Temurin 21) and Maven 3.9+.

```
mvn test          # run the unit tests
mvn package       # build target/maplecfo.jar (all libraries included)
```

### GUI (JavaFX)
```
java -jar target/maplecfo.jar gui
```
The window has a sidebar with one page per feature:

| Group | Pages |
|---|---|
| — | **Home** (getting-started checklist, this month's numbers, things that need your OK, quick question box) · **Ask MapleCFO** (AI chat) |
| Money | **Transactions** (import a bank CSV, fix categories in the table) · **Budgets** · **Subscriptions & bills** · **Accounts & net worth** |
| Plan | **Savings goals** · **Can I afford it?** · **TFSA · RRSP · FHSA** · **Debt payoff** · **Retirement (FIRE)** |
| Reports | **Monthly report** · **Settings** (AI status, automatic import folder, contribution limits, reminders) |

New items are added with a button that opens a short form (for example **Add account**, **New goal**, **Set a budget**).
Undo/Redo are at the top right (Cmd/Ctrl+Z, Cmd/Ctrl+Shift+Z). While the window is open, CSV files saved into
the import folder (default `~/.maplecfo/inbox`, change it in **Settings**) are imported automatically.
At the start of every month, Home shows a short **monthly check-in** (import last month's CSVs, update balances,
review budgets and TFSA/RRSP/FHSA room) until you mark it done. The look uses the open-source AtlantaFX theme.

### Command-line interface
```
java -jar target/maplecfo.jar --help
java -jar target/maplecfo.jar            # interactive mode (undo/redo and AI proposals work across commands)
```
Data is stored locally in `~/.maplecfo/maplecfo.db` (change it with `--db <file>` or the `MAPLECFO_DB` environment variable).

**Demo dataset:** `sample-data/demo/load-demo.sh` loads 22 months of fake data (8 accounts, budgets, goals, debts,
TFSA/RRSP/FHSA history) into a separate `~/.maplecfo/demo.db`; then run the app with
`MAPLECFO_DB=~/.maplecfo/demo.db java -jar target/maplecfo.jar gui`. See [`sample-data/README.md`](sample-data/README.md).

Example session with the fake sample data:
```
# F01/F02 import and categorise
java -jar target/maplecfo.jar import sample-data/td_chequing_sample.csv -a chequing      # bank format detected automatically
java -jar target/maplecfo.jar import sample-data/rbc_visa_sample.csv -a visa -p RBC         # or choose it with -p
java -jar target/maplecfo.jar tx list --review
java -jar target/maplecfo.jar tx list --from 2026-09-01 --to 2026-10-31 --category DINING --out   # filters combine
# F03 net worth, F09 goals, F11 affordability
java -jar target/maplecfo.jar account add "TD Chequing" CHEQUING 2500 --bank TD
java -jar target/maplecfo.jar account add "RBC Visa" CREDIT_CARD 800 --bank RBC
java -jar target/maplecfo.jar networth
java -jar target/maplecfo.jar goal add "Emergency fund" 5000 --by 2027-06-30 --saved 1000
java -jar target/maplecfo.jar goal list
java -jar target/maplecfo.jar afford 1500 --by 2027-03-31
# F04 budgets, F05 subscriptions
java -jar target/maplecfo.jar budget set DINING 150 -m 2026-10
java -jar target/maplecfo.jar budget status -m 2026-10
java -jar target/maplecfo.jar recurring
# F06 registered accounts, F14 RRSP estimate
java -jar target/maplecfo.jar profile set --birth-year 2003 --resident-since 2010 --rrsp-limit 5200 --fhsa-opened 2025
java -jar target/maplecfo.jar room
java -jar target/maplecfo.jar room check TFSA 3000
java -jar target/maplecfo.jar rrsp-estimate -y 2027
java -jar target/maplecfo.jar room log RRSP 15000 --kind HBP_WITHDRAWAL --date 2026-05-01   # Home Buyers' Plan
java -jar target/maplecfo.jar room                                                     # shows what to repay
# F07 FIRE, F08 debt payoff
java -jar target/maplecfo.jar fire --invested 10000 --save 15000 --spend 40000 --age 23
java -jar target/maplecfo.jar debt add "RBC Visa" --balance 2400 --apr 20.99 --min 60
java -jar target/maplecfo.jar debt plan --compare --extra 200
# F10 AI CFO, F12 monthly report
java -jar target/maplecfo.jar ask "How much did I spend on dining last month?"
java -jar target/maplecfo.jar ask "Can I afford a 1500 dollar trip by March?"
java -jar target/maplecfo.jar report -m 2026-09
# F16-F19 new AI features (with a key in .env; F17-F19 also work in demo mode with fixed rules)
java -jar target/maplecfo.jar learn-format sample-data/demo/errors/unknown_bank_format.csv --name Tangerine   # preview
java -jar target/maplecfo.jar learn-format sample-data/demo/errors/unknown_bank_format.csv --name Tangerine --save -a chequing
java -jar target/maplecfo.jar review -m 2026-10            # AI monthly review + proposed budgets (confirm in interactive mode)
java -jar target/maplecfo.jar tx find uber eats over 30 in october
java -jar target/maplecfo.jar extra 3000
# F13 auto-import and reminders, F15 limits
java -jar target/maplecfo.jar inbox ~/Downloads/bank          # choose the folder MapleCFO watches for CSVs
java -jar target/maplecfo.jar watch --once
java -jar target/maplecfo.jar reminders
java -jar target/maplecfo.jar checkin                          # the monthly check-in list (checkin --done when finished)
java -jar target/maplecfo.jar limits refresh --force
```
Changes the AI (or the contribution detector) proposes are only applied after `confirm <id>`; use interactive mode or the GUI for that, because proposals live only while the app is open.

### Standalone agent: run one task from a file
Run the agent directly from a terminal on a task written in plain English in a text file:

```
java -jar target/maplecfo.jar -LLMAPI -input sample-data/tasks/budget-check.txt
```

The whole file is one task (lines starting with `#` are ignored). The agent picks its own tools, works for up to
`-max-steps` steps, prints the result and exits. Changes it wants to make (for example a new budget) are only listed,
unless you add `-confirm`.

| Option | Meaning |
|---|---|
| `-input <file>` (also `-i`, `--input`) | The task file. Use `-` to read the task from standard input. |
| `-LLMAPI` (also `--llm-api`) | Use the real LLM API (Claude, key in `.env`). Stops with an error if no key is set, instead of falling back to demo mode. |
| `-offline` | Do not call the LLM API; use the built-in demo rules (no key or network needed). |
| `-model <name>` | The model, e.g. `claude-haiku-5-5` (default: `LLM_MODEL` in `.env`, else `claude-haiku-5-5`). |
| `-max-steps <n>` | Most tool-calling steps the agent may take, 1-20 (default 10). |
| `-confirm` | Apply the changes the agent proposes. Without it nothing in your data changes. |
| `-json` | Print the result as JSON (task, answer, tools used, grounded, proposed and applied changes, model). |
| `-output <file>` (also `-o`) | Also save the result to a file. |
| `--db <file>` | Database to use (default `~/.maplecfo/maplecfo.db`, or `MAPLECFO_DB`). |

Ready-made task files are in [`sample-data/tasks/`](sample-data/tasks). Working example with the demo data
(`sample-data/demo/load-demo.sh` creates it):

```
$ java -jar target/maplecfo.jar --db ~/.maplecfo/demo.db -LLMAPI -input sample-data/tasks/afford-laptop.txt
Task: Can I afford a $1,500 laptop by March 31, 2027? Answer in two sentences.
Model: claude-haiku-5-5  (LLM API)

<the agent's answer>

Tools used: affordability
Every amount checked against the tool results: yes
```

```
java -jar target/maplecfo.jar --db ~/.maplecfo/demo.db -LLMAPI -input sample-data/tasks/set-budget.txt -confirm
java -jar target/maplecfo.jar --db ~/.maplecfo/demo.db -LLMAPI -input sample-data/tasks/monthly-review.txt -max-steps 12 -output review.txt
echo "How much TFSA room do I have?" | java -jar target/maplecfo.jar -input -
java -jar target/maplecfo.jar -offline -input sample-data/tasks/budget-check.txt -json      # no key needed
```

### CLI input from a file, standard input or an API
Besides typing commands, the CLI accepts its input in four other ways. All of them run the same commands through the
same facade, so the results are the same as when typed (useful for scripts and for the Stage 3 tests).

| Input | Example |
|---|---|
| Command arguments | `java -jar target/maplecfo.jar budget status -m 2026-10` |
| A script file, one command per line (`#` = comment; one session, so `confirm` and `undo` work across lines) | `java -jar target/maplecfo.jar run sample-data/cli/demo-script.txt` |
| Standard input (a script, or questions) | `cat my-commands.txt \| java -jar target/maplecfo.jar run -`<br>`echo "How much TFSA room do I have?" \| java -jar target/maplecfo.jar ask -`<br>`java -jar target/maplecfo.jar < my-commands.txt` (interactive mode reading a file) |
| A file of questions for the AI, with JSON output (one JSON object per line) | `java -jar target/maplecfo.jar ask --file sample-data/cli/questions.txt --json` |
| A local HTTP API (127.0.0.1 only) | `java -jar target/maplecfo.jar serve --port 8080`, then open <http://127.0.0.1:8080/> in a browser for the list of endpoints, or:<br>`curl "http://127.0.0.1:8080/ask?question=How+much+TFSA+room+do+I+have%3F"`<br>`curl localhost:8080/health`<br>`curl -X POST localhost:8080/ask -d '{"question":"How much TFSA room do I have?"}'`<br>`curl -X POST localhost:8080/command -d '{"command":"budget status -m 2026-10"}'` |

`run` exits with code 1 if any command failed (add `--stop-on-error` to stop at the first one). The JSON from `ask --json`
and `/ask` has `question`, `answer`, `toolsUsed`, `grounded` (every dollar amount matched the tool results),
`proposedActions`, `demoMode` and `model`.

### Local configuration (API key)
```
cp .env.example .env
```
Then put your own key in `.env`. The `.env` file is git-ignored, so the key is never committed.
Without a key, MapleCFO runs in **demo mode**: an offline mock model answers from the same tools, so every feature can still be tried.

Optional settings (in `.env` or as environment variables): `LLM_MODEL` (default `claude-haiku-5-5`), `LLM_WORKSPACE_ID`, `MAPLECFO_DB`, `MAPLECFO_INBOX` (auto-import folder; overrides the one chosen in Settings), `MAPLECFO_LIMITS_URL`.

### Weekly limits bot (F15)
`.github/workflows/limits-update.yml` runs every Monday. It reads the CRA limits page, validates any new TFSA/RRSP numbers and opens a pull request for review. The app downloads `contribution_limits.json` from this repository at most once a week, validates it again and keeps a local cache.

## Stage 3: KUMA evaluation
The KUMA evaluation runs in Docker from a fresh clone. It needs no Java, Maven or Python on your machine. All files are in
[`kuma/`](kuma/README.md): a multi-stage `kuma/Dockerfile` (builds the jar and the deterministic demo database), the exact
`kuma/requirement.md` used for the official runs, and the course-provided KUMA-Java scripts in `kuma/course/` (unchanged).

Prerequisites: Docker, an Anthropic API key (`LLM_API_KEY`) and a KUMA API key (`KUMA_API_KEY`). Type the keys into the terminal
only, never into a file. From the repository root:

```bash
docker build -f kuma/Dockerfile -t java-agent-eval:course .

# Offline smoke test (mock model, no keys, no cost); PowerShell: $env:MAPLECFO_EVAL_MOCK='1' etc.
mkdir -p results
export MAPLECFO_EVAL_MOCK=1 PREFLIGHT_INPUTS='["How much did I spend on dining last month?", "Set my dining budget for December to $300.", "confirm A1"]'
docker run --rm -e MAPLECFO_EVAL_MOCK -e PREFLIGHT_INPUTS --mount "type=bind,source=$PWD/results,target=/results" java-agent-eval:course python preflight.py
unset MAPLECFO_EVAL_MOCK

# Real-model preflight, then the official run
read -rsp 'Anthropic API key: ' LLM_API_KEY; echo; export LLM_API_KEY
docker run --rm -e LLM_API_KEY -e PREFLIGHT_INPUTS --mount "type=bind,source=$PWD/results,target=/results" java-agent-eval:course python preflight.py
read -rsp 'KUMA API key: ' KUMA_API_KEY; echo; export KUMA_API_KEY KUMA_MAX_STEPS=3
docker run --rm -e KUMA_API_KEY -e LLM_API_KEY -e KUMA_MAX_STEPS --mount "type=bind,source=$PWD/results,target=/results" java-agent-eval:course
```
Windows PowerShell versions of every command, expected output and where the report is saved are in [`kuma/README.md`](kuma/README.md).
The 10 official KUMA runs used commit `47201f8`, before the Prompt 5 fix (`6c8c20e`).
Results, my analysis of each run and the before/after retest: [Stage 3 report](docs/stage3/stage3-report.pdf) and [`docs/stage3/`](docs/stage3/kuma-runs.md).

## Tech stack
Java 21 · JavaFX (GUI) · picocli (CLI) · SQLite · Anthropic Claude API · GitHub Actions · JUnit 5 · KUMA

## Design at a glance
- **19 features**: the 15 designed in Stage 1 plus 4 new AI features in Stage 2 (F16-F19)
- **8 design patterns:** Facade, Adapter, Template Method, Factory Method, Strategy, Observer, Command, Composite

📄 Full design (UML, use cases, sequence diagrams, traceability): [Stage 1 Design Report](docs/stage1/Stage1_Design_Report.md) · [PDF](docs/stage1/Stage1_Design_Report.pdf)

## Project stages
| Stage | Status |
|---|---|
| 1: Design | ✅ Done |
| 2: Build with AI | ✅ Done: all 19 features built (GUI + CLI). [Stage 2 report](docs/stage2/stage2-report.pdf) · [GUI video](https://youtu.be/VF4bBqEF96I) · [CLI video](https://youtu.be/kkj3KK_1WIg) · [task video](https://youtu.be/auhjH8u_IQE) · [AI collaboration log](docs/stage2/AI_Collaboration_Log.md) |
| 3: Testing (JUnit + KUMA) | ✅ Done: 330 JUnit tests, 10 official KUMA runs, one fix retested. [Stage 3 report](docs/stage3/stage3-report.pdf) · [KUMA runs and analyses](docs/stage3/kuma-runs.md) · [retest](docs/stage3/retest.md) · [Claude Code log](docs/stage3/claude-code-log.md) · [test map](docs/stage3/test-map.md) · [evidence](docs/stage3/evidence/README.md) |

> *Educational project: MapleCFO provides financial information, not professional financial advice.*
