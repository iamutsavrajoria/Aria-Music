#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Attack-surface guard: no new exported component, intent filter, permission, cleartext or allowBackup change, no deep links.
# Logic in check_manifest_surface.py; self-tested by test_check_manifest_surface.py. Usage: check-manifest-surface.sh [repo-root]
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
python3 "$here/check_manifest_surface.py" "${1:-$here/..}"
