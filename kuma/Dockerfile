# syntax=docker/dockerfile:1
# KUMA evaluation image for MapleCFO. Build from the REPOSITORY ROOT (the build context is the whole repo,
# filtered by the allowlist in /.dockerignore):
#
#   docker build -f kuma/Dockerfile -t java-agent-eval:course .
#
# Stage "build" compiles the agent and builds the deterministic demo database (no API key is used).
# The final stage is the course-demo image: the course-provided KUMA scripts in /lesson, and
# requirement.md + my-agent.jar + demo.db in /workspace. No key is ever copied into the image.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml ./
COPY src/ src/
COPY sample-data/ sample-data/
# A Windows checkout may give the shell scripts CRLF line endings; normalise them inside the image only.
RUN sed -i 's/\r$//' sample-data/demo/*.sh
# The evaluation never opens the GUI. Pin JavaFX to its linux (x86-64) jars so the build also works on ARM hosts
# (Apple Silicon, ARM Linux), where JavaFX 21 has no linux-aarch64 artifacts. The pom is not changed.
RUN --mount=type=cache,target=/root/.m2 mvn -q -DskipTests -Djavafx.platform=linux package
# Deterministic: build-eval-db.sh sets LLM_API_KEY="" so categories come from the rules only.
RUN bash sample-data/demo/build-eval-db.sh

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends python3-venv \
    && rm -rf /var/lib/apt/lists/*
RUN python3 -m venv /opt/runner
ENV PATH="/opt/runner/bin:${PATH}"
WORKDIR /lesson
RUN python -m pip install --no-cache-dir "kuma-defuzex[otlp]==0.3.10"
COPY kuma/course/evaluate.py kuma/course/preflight.py kuma/course/java_session.py kuma/course/local_model.py ./
COPY kuma/requirement.md /workspace/
COPY --from=build /src/target/maplecfo.jar /workspace/my-agent.jar
COPY --from=build /src/target/eval/demo.db /workspace/demo.db
ENV MAPLECFO_EVAL_DB_TEMPLATE=/workspace/demo.db
ENV OTEL_TRACES_EXPORTER=otlp OTEL_METRICS_EXPORTER=none OTEL_LOGS_EXPORTER=none
ENV PYTHONUNBUFFERED=1
CMD ["python", "evaluate.py"]
