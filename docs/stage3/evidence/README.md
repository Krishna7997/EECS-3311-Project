# Stage 3 evidence (KUMA)

Copied unchanged from the local KUMA folders, after checking them for API keys and tokens (none found).
KUMA's own Evidence handling redacts credentials before saving.

- `kuma-results/`: the `results/` folder of the official runs (image built from commit `47201f8`).
  - `run_<id>-case.json`: the KUMA-generated Case; `run_<id>.json`: the Judge report (10 official runs).
  - `.kuma/runs/<id>/submissions/step-*.json`: each submitted answer with its trace evidence.
  - Also kept: the 6 attempts that failed on KUMA's side (no report) and the two preflight runs.
    The table in `../kuma-runs.md` lists which run ID is which.
- `retest-before/`, `retest-after/`: the before/after preflight for the fix (`../retest.md`),
  old image (`47201f8`) and fixed image (`6c8c20e`).
