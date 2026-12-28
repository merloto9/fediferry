#!/usr/bin/env bash
#
# Prints a version's section of CHANGELOG.md, and fails if there is none. A
# pre-release (1.2.3-rc.1) without its own may use *Unreleased*.
#
#     scripts/changelog-section.sh 1.2.3

set -euo pipefail

name=${1:?version, without the leading v}
file=$(cd "$(dirname "$0")/.." && pwd)/CHANGELOG.md

section() {
    awk -v head="## [$1]" '
        index($0, head) == 1 { found = 1; next }
        found && /^## \[/ { exit }
        found && (NF || started) { started = 1; print }
    ' "$file"
}

text=$(section "$name")
if [ -z "$text" ] && [[ "$name" == *-* ]]; then text=$(section Unreleased); fi
if [ -z "$text" ]; then
    echo "::error::CHANGELOG.md has no entry for $name" >&2
    exit 1
fi
printf '%s\n' "$text"
