#!/usr/bin/env bash
set -Eeuo pipefail

mapfile_supported=false
if type mapfile >/dev/null 2>&1; then mapfile_supported=true; fi

if [[ "$mapfile_supported" == true ]]; then
  mapfile -t reports < <(find boshi-server -path '*/build/test-results/test/TEST-*.xml' -type f | sort)
else
  reports=()
  while IFS= read -r report; do
    [[ -n "$report" ]] && reports+=("$report")
  done < <(find boshi-server -path '*/build/test-results/test/TEST-*.xml' -type f | sort)
fi

[[ ${#reports[@]} -gt 0 ]] || { echo "No JUnit reports were produced" >&2; exit 1; }

if grep -E '<testsuite[^>]+skipped="[1-9][0-9]*"' "${reports[@]}"; then
  echo "At least one test was skipped; CI requires the complete suite" >&2
  exit 1
fi

echo "JUNIT_COMPLETE reports=${#reports[@]}"
