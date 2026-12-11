#!/usr/bin/env bash
set -euo pipefail

REPO="${SLURM_SUBMIT_DIR:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}"
SCRIPT_DIR="${REPO}/prolead"

if [ $# -ne 2 ]; then
    echo "usage: ./prolead/run.sh <basename> <top_module>" >&2
    exit 1
fi

FLAKE="${PROLEAD_FLAKE:-${REPO}}"
RESULTS="${SCRIPT_DIR}/results/$1"
mkdir -p "${RESULTS}"

nix run --no-eval-cache "${FLAKE}#prolead" -- \
    -l "${SCRIPT_DIR}/nang45.json" \
    -n nang45 \
    -d "${SCRIPT_DIR}/gate/$1.v" \
    -m "$2" \
    -c "${SCRIPT_DIR}/config/$1.json" \
    -r "${RESULTS}" \
    2>&1 | tee "${RESULTS}/report.log"
