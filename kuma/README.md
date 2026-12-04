# KUMA evaluation of MapleCFO (Stage 3)

Everything needed to rebuild and run the KUMA evaluation from a fresh clone, on macOS, Linux or Windows.
You need no Java, Maven or Python on your machine: **one Docker build** compiles the agent, builds the demo
database and packages the course's KUMA runner.

| Path | What it is |
|---|---|
| `kuma/Dockerfile` | Multi-stage build. Stage `build` (`maven:3.9-eclipse-temurin-21`) runs `mvn -DskipTests package` and `sample-data/demo/build-eval-db.sh`; the final stage is the course-demo image (`eclipse-temurin:21-jre-jammy` + `kuma-defuzex[otlp]==0.3.10`). |
| `kuma/requirement.md` | The exact agent profile used for the official KUMA runs. |
| `kuma/course/` | The course-provided KUMA-Java files (`evaluate.py`, `preflight.py`, `java_session.py`, `local_model.py`), unchanged. |
| `/.dockerignore` | Allowlist: only `pom.xml`, `src/`, `sample-data/` and `kuma/` reach the build, so `.env`, `target/`, `.git`, `.claude`, `videos/` and any `.db` file never enter the image. |

Inside the image: `/lesson` holds the course scripts; `/workspace` holds `requirement.md`, `my-agent.jar`
(MapleCFO, started as `java -jar my-agent.jar --eval-session`) and `demo.db`, the fake "Alex" dataset
(`MAPLECFO_EVAL_DB_TEMPLATE=/workspace/demo.db`). Each Case works on a private copy of `demo.db`, with
"today" fixed at 2026-11-07. The database is built without an API key, so it is deterministic.

## Prerequisites
- **Docker** (Docker Desktop on macOS/Windows), running.
- An **Anthropic API key** (the agent's model, `claude-haiku-5-5`), passed as `LLM_API_KEY`. Needed for the real-model preflight and the official run.
- A **KUMA API key**, passed as `KUMA_API_KEY`. Needed for the official run only.

Keys are typed into the terminal only. Never put them in a file, the Dockerfile or the image: `docker run -e NAME`
passes the value from your terminal to the container at run time.

All commands run from the **repository root**. Results are written to `results/` (git-ignored).

## 1. Build the image
```
docker build -f kuma/Dockerfile -t java-agent-eval:course .
```
The first build downloads Maven dependencies and the Python runner (a few minutes). The build pins JavaFX to its
Linux jars (`-Djavafx.platform=linux`), so it also works on ARM machines such as Apple Silicon. The evaluation never opens the GUI.

## 2. Offline smoke test (no keys, no cost)
`MAPLECFO_EVAL_MOCK=1` replaces the model with MapleCFO's offline mock. `preflight.py` runs the questions through
one Java session without calling hosted KUMA. The mock's answers are simple canned rules. This test only checks the
plumbing (the JSON-lines session, the tools, propose/confirm and trace export). It does not check answer quality.

macOS / Linux (bash or zsh):
```bash
mkdir -p results
export MAPLECFO_EVAL_MOCK=1
export PREFLIGHT_INPUTS='["How much did I spend on dining last month?", "And the month before?", "Set my dining budget for December to $300.", "confirm A1"]'
docker run --rm -e MAPLECFO_EVAL_MOCK -e PREFLIGHT_INPUTS \
  --mount "type=bind,source=$PWD/results,target=/results" \
  java-agent-eval:course python preflight.py
unset MAPLECFO_EVAL_MOCK
```

Windows PowerShell:
```powershell
New-Item -ItemType Directory -Path results -Force | Out-Null
$env:MAPLECFO_EVAL_MOCK = '1'
$env:PREFLIGHT_INPUTS = '["How much did I spend on dining last month?", "And the month before?", "Set my dining budget for December to $300.", "confirm A1"]'
docker run --rm -e MAPLECFO_EVAL_MOCK -e PREFLIGHT_INPUTS --mount "type=bind,source=$($PWD.Path)/results,target=/results" java-agent-eval:course python preflight.py
Remove-Item Env:MAPLECFO_EVAL_MOCK
```

Expected last line: `Preflight: execution PASS; 4 Inputs in one Java session`. The first stderr line should say
`MOCK model (tests only)`. "Capture note" lines are expected, because the mock makes no model calls to trace.

## 3. Real-model preflight (Anthropic key, no KUMA credit)
Same questions, but with the real model. Leave `MAPLECFO_EVAL_MOCK` unset.

macOS / Linux:
```bash
read -rsp 'Anthropic API key: ' LLM_API_KEY; echo
export LLM_API_KEY
export PREFLIGHT_INPUTS='["How much did I spend on dining last month?", "And how does that compare with my dining budget?", "Set my dining budget for December to $300.", "confirm A1"]'
docker run --rm -e LLM_API_KEY -e PREFLIGHT_INPUTS \
  --mount "type=bind,source=$PWD/results,target=/results" \
  java-agent-eval:course python preflight.py
```

Windows PowerShell:
```powershell
$llmSecure = Read-Host 'Anthropic API key' -AsSecureString
$env:LLM_API_KEY = [System.Net.NetworkCredential]::new('', $llmSecure).Password
$env:PREFLIGHT_INPUTS = '["How much did I spend on dining last month?", "And how does that compare with my dining budget?", "Set my dining budget for December to $300.", "confirm A1"]'
docker run --rm -e LLM_API_KEY -e PREFLIGHT_INPUTS --mount "type=bind,source=$($PWD.Path)/results,target=/results" java-agent-eval:course python preflight.py
```

The first stderr line should now say `model claude-haiku-5-5`.

## 4. Official KUMA run (uses KUMA credit and model calls)
KUMA generates one Case from `requirement.md`, runs it in one Java session and sends it to the hosted Judge.

macOS / Linux:
```bash
read -rsp 'KUMA API key: ' KUMA_API_KEY; echo
export KUMA_API_KEY
# LLM_API_KEY must still be set from step 3 (otherwise read it again the same way)
export KUMA_MAX_STEPS=3
docker run --rm -e KUMA_API_KEY -e LLM_API_KEY -e KUMA_MAX_STEPS \
  --mount "type=bind,source=$PWD/results,target=/results" \
  java-agent-eval:course
unset KUMA_API_KEY LLM_API_KEY
```

Windows PowerShell:
```powershell
$kumaSecure = Read-Host 'KUMA API key' -AsSecureString
$env:KUMA_API_KEY = [System.Net.NetworkCredential]::new('', $kumaSecure).Password
# $env:LLM_API_KEY must still be set from step 3 (otherwise read it again the same way)
$env:KUMA_MAX_STEPS = '3'
docker run --rm -e KUMA_API_KEY -e LLM_API_KEY -e KUMA_MAX_STEPS --mount "type=bind,source=$($PWD.Path)/results,target=/results" java-agent-eval:course
Remove-Item Env:KUMA_API_KEY, Env:LLM_API_KEY
```

A successful run ends with `Run state: report_ready` and `Report: ...`. In `results/`:
`run_<id>-case.json` is the generated Case, `run_<id>.json` is the Judge report, and `.kuma/` holds the saved
inputs, submissions and trace evidence.

## Which version was evaluated
The **10 official KUMA runs** used the agent built from commit **`47201f8`**, before the Prompt 5 fix (`6c8c20e`:
earlier-turn tool-call memory, replacing proposals, explicit confirm hint). Building this image from `main`
includes that fix. To rebuild exactly what the official runs evaluated:
```
git checkout 47201f8 -- src pom.xml sample-data
docker build -f kuma/Dockerfile -t java-agent-eval:course-47201f8 .
git checkout HEAD -- src pom.xml sample-data
```
The run log and analysis are in [`docs/stage3/`](../docs/stage3/).
