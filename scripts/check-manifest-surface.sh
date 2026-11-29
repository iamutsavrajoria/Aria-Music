#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Attack-surface guard over the app, every module and the gms manifests: nothing exported or filtered beyond MainActivity and AriaPlaybackService,
# no new permission, no cleartext or allowBackup change, no deep links.
# Logic in check_manifest_surface.py; self-tested by test_check_manifest_surface.py. Usage: check-manifest-surface.sh [repo-root]
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
python3 "$here/check_manifest_surface.py" "${1:-$here/..}"
