#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR=$(dirname "$(readlink -f "$0")")
REPO_ROOT=$(readlink -f "$SCRIPT_DIR/../..")
XAS99=${XAS99:-/home/matthew/toolchains/xdt99-3.6.5/xas99.py}
OUT_DIR="$REPO_ROOT/src/main/resources/runtime/ti99"

mkdir -p "$OUT_DIR"
python3 "$XAS99" -b -R -a ">A008" "$SCRIPT_DIR/interpreter.asm" -o "$OUT_DIR/runtime.bin"
