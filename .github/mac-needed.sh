#!/usr/bin/env bash
# Whether a change needs the macOS job of an engine workflow (archive-engine.yml, file-engine.yml):
# hosted macOS runners are scarce (a job can wait 15 minutes and more), so a change that only
# touches portable Kotlin is tested on Linux and Windows, and the Mac runs for what can differ on
# it: native code, build files, the workflow, and code that names a system, a native library or
# the macOS PDF helper.
#
#   .github/mac-needed.sh <base> <head> <path regex>
#
# Prints true or false. Any doubt (no base, a base not in the clone, a failing diff) prints true.
set -uo pipefail

base="${1:-}" head="${2:-HEAD}" paths="${3:-}"
always='^(\.github/mac-needed\.sh|gradle/|kotlin/gradle/)'
# Words in a changed line that mean the code can behave differently on a Mac.
words='dylib|darwin|mac ?os|os\.name|getProperty\("os|loadLibrary|System\.load|[Nn]ative|CoreGraphics|\.so\b|\.dll\b|File\.separator|pathSeparator|ProcessBuilder'

if [ -z "$base" ] || [ -z "$paths" ] || [ "$base" = 0000000000000000000000000000000000000000 ] || ! git cat-file -e "$base^{commit}" 2>/dev/null; then
  echo true; exit 0
fi
files="$(git diff --name-only "$base" "$head" 2>/dev/null)" || { echo true; exit 0; }
[ -n "$files" ] || { echo false; exit 0; }
if printf '%s\n' "$files" | grep -qE "$paths|$always"; then echo true; exit 0; fi
# Portable-looking files: the Mac only when a changed line names a system or native code.
code="$(printf '%s\n' "$files" | grep -E '\.(kt|kts|java)$')"
if [ -n "$code" ] && git diff -U0 "$base" "$head" -- $code 2>/dev/null | grep -E '^[-+][^-+]' | grep -qE "$words"; then
  echo true; exit 0
fi
echo false
