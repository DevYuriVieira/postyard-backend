#!/usr/bin/env bash
set -euo pipefail

MAX_LINES="${MAX_LINES:-500}"
VIOLATIONS=0

while IFS= read -r -d '' file; do
  lines=$(wc -l < "$file")
  if (( lines > MAX_LINES )); then
    printf "LOC_VIOLATION: %4d lines (> %d) %s\n" "$lines" "$MAX_LINES" "$file" >&2
    VIOLATIONS=$((VIOLATIONS + 1))
  fi
done < <(find services scripts -type f \( -name '*.java' -o -name '*.sql' -o -name '*.yaml' -o -name '*.yml' -o -name '*.sh' -o -name 'Dockerfile' \) -not -path '*/target/*' -print0)

if (( VIOLATIONS > 0 )); then
  echo "Code hygiene gate failed: ${VIOLATIONS} file(s) exceeded ${MAX_LINES} lines." >&2
  exit 1
fi

echo "Code hygiene gate passed: every source and script file is <= ${MAX_LINES} lines."
