#!/usr/bin/env bash
# Builds the database every KUMA evaluation Case starts from: target/eval/demo.db.
# --eval-session copies it (MAPLECFO_EVAL_DB_TEMPLATE) to a temporary folder, so the file itself never changes.
#
#   sample-data/demo/build-eval-db.sh
#   MAPLECFO_EVAL_DB_TEMPLATE=target/eval/demo.db java -jar target/maplecfo.jar --eval-session
#
# The build is deterministic: LLM_API_KEY is set to an empty value (which also hides any key in .env),
# so categories come from the rules only, never from the model. The .db file is git-ignored.
set -euo pipefail
cd "$(dirname "$0")/../.."
export LLM_API_KEY=""
export MAPLECFO_DEMO_DB="$PWD/target/eval/demo.db"
export MAPLECFO_DEMO_INBOX="$PWD/target/eval/inbox"
sample-data/demo/load-demo.sh --fresh > /dev/null
echo "Evaluation database: $MAPLECFO_DEMO_DB"
