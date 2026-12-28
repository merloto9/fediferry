#!/usr/bin/env bash
#
# Checks a version to release against the tags there are, one per line on
# stdin, and prints what the release workflow needs:
#
#     git tag --list 'v*' | scripts/release-version.sh 1.2.3
#
#     name=1.2.3
#     code=10203
#     tag=v1.2.3
#
# The version code is what Android compares, so it has to be higher than that
# of every full release before. Pre-release tags (v1.2.3-rc.1) don't count.

set -euo pipefail

name=${1:?version, without the leading v}

fail() { echo "::error::$*" >&2; exit 1; }

code() {
    local major minor patch
    IFS=. read -r major minor patch <<<"${1%%-*}"
    echo $((10#$major * 10000 + 10#$minor * 100 + 10#$patch))
}

[[ "$name" =~ ^[0-9]+\.[0-9]{1,2}\.[0-9]{1,2}(-[0-9A-Za-z.]+)?$ ]] \
    || fail "Version '$name' is not major.minor.patch, with minor and patch below 100"
new=$(code "$name")

while IFS= read -r tag; do
    [ "$tag" != "v$name" ] || continue
    [[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || continue
    old=$(code "${tag#v}")
    [ "$new" -gt "$old" ] || fail "Version $name is not higher than $tag"
done

echo "name=$name"
echo "code=$new"
echo "tag=v$name"
