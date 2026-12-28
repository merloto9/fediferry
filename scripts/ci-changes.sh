#!/usr/bin/env bash
#
# Reads changed file names, one per line, and prints what CI has to check:
#
#     app=true|false
#     server=true|false
#
# Anything not known to concern only one side checks both, so a new file or
# folder is never skipped by accident.

set -euo pipefail

app=false
server=false

while IFS= read -r file; do
    case "$file" in
        "") ;;
        app/*.md|server/*.md|shared/*.md|orga/*) ;;
        app/*|keystore/*|scripts/app-smoke-test.sh) app=true ;;
        server/*|.dockerignore) server=true ;;
        */*) app=true; server=true ;;
        *.md|LICENSE|.gitignore) ;;
        *) app=true; server=true ;;
    esac
done

echo "app=$app"
echo "server=$server"
