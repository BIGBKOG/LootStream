#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RAW_OUT="${1:-$SCRIPT_DIR/LootStream-Roku.zip}"
mkdir -p "$(dirname "$RAW_OUT")"
OUT_DIR="$(cd "$(dirname "$RAW_OUT")" && pwd)"
OUT_ZIP="$OUT_DIR/$(basename "$RAW_OUT")"

rm -f "$OUT_ZIP"
(
  cd "$SCRIPT_DIR"
  zip -r -9 "$OUT_ZIP" \
    manifest \
    source \
    components \
    images \
    -x "*.DS_Store"
)

echo "Built Roku sideload package: $OUT_ZIP"
