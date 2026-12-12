#!/usr/bin/env sh
set -eu

ROOT=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
if [ ! -f "$ROOT/.build/creator-commerce.jar" ]; then
    echo "CLI is not installed. Run $ROOT/scripts/install-local.sh first." >&2
    exit 1
fi
exec java -jar "$ROOT/.build/creator-commerce.jar" "$@"

