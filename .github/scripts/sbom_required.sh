#!/usr/bin/env bash
# Select SBOM generation from committed changes; fail closed on bad Git references.
set -euo pipefail
if [[ "$EVENT" != pull_request && "$EVENT" != merge_group ]]; then
  echo 'required=true' >> "$GITHUB_OUTPUT"
  exit 0
fi
git cat-file -e "${PR_BASE}^{commit}"
if git diff --quiet "$PR_BASE" HEAD -- \
  ':(glob)**/*.gradle' ':(glob)**/*.gradle.kts' \
  ':(glob)**/gradle.properties' 'gradle/**' 'gradlew' 'gradlew.bat' \
  ':(glob)**/gradle.lockfile' ':(glob)**/*.lockfile' \
  ':(glob)**/package.json' ':(glob)**/package-lock.json' \
  ':(glob)**/npm-shrinkwrap.json' ':(glob)**/.npmrc' \
  '.github/workflows/supply-chain.yml' '.github/scripts/gradle_ci.py' \
  '.github/scripts/report_sbom_licenses.py' '.github/scripts/test_report_sbom_licenses.py' \
  '.github/scripts/sbom_required.sh' '.github/scripts/test_sbom_required.py' \
  'config/quality/sbom.init.gradle'; then
  echo 'required=false' >> "$GITHUB_OUTPUT"
else
  status=$?
  if [[ "$status" != 1 ]]; then
    exit "$status"
  fi
  echo 'required=true' >> "$GITHUB_OUTPUT"
fi
