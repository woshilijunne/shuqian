#!/bin/sh
set -eu
SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
exec powershell.exe -NoProfile -File "$SCRIPT_DIR/build.ps1" "$@"
