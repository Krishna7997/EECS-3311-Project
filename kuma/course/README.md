# Course-provided KUMA-Java files

`evaluate.py`, `preflight.py`, `java_session.py` and `local_model.py` are the course-provided files from the
KUMA-Java course template (`course-demo/`), copied here **unchanged** so the evaluation can be rebuilt from this
repository alone. They are not MapleCFO code; do not edit them.

| File | Role |
|---|---|
| `evaluate.py` | Official KUMA runner: generates one Case, runs it in one Java session, submits it for Judge. |
| `preflight.py` | Local self-check: runs `PREFLIGHT_INPUTS` through the same Java session, no hosted KUMA calls. |
| `java_session.py` | Starts `java -jar /workspace/my-agent.jar --eval-session` and speaks the JSON-lines protocol. |
| `local_model.py` | Mock model for the course's calculator example only (not used by MapleCFO). |

See [`../README.md`](../README.md) for how to build and run the evaluation image.
