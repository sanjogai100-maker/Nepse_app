#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
cd "$ROOT_DIR"

# Never package a release from a source tree that fails its local quality gate.
./gradlew test lintDebug

# Create a source-only snapshot. Git's exclude rules omit build output, IDE
# state, credentials (.env, *.jks) and other local artifacts.
BACKUP_FILE="$ROOT_DIR/backup_anepse_$(date +%Y%m%d_%H%M%S).zip"
cd "$ROOT_DIR"
git ls-files --cached --others --exclude-standard --exclude='backup_*.zip' |
  while IFS= read -r file; do
    [[ -f "$file" ]] && printf '%s\n' "$file"
  done | zip -q "$BACKUP_FILE" -@
echo "Source snapshot created at $BACKUP_FILE"

cd "$ROOT_DIR"
./gradlew release
echo "Anepse release artifacts are available under $ROOT_DIR/release"
