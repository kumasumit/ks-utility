#!/usr/bin/env bash
# Which of ci.yml's jobs a change needs: changed file paths on standard input, one per line;
# prints kotlin=<modules>, rust=<true|false> and typescript=<true|false>.
set -euo pipefail
json=false update=false lang=false theme=false rust=false typescript=false
while IFS= read -r f; do
  case "$f" in
    .github/workflows/ci.yml | .github/ci-changes.sh) json=true update=true lang=true theme=true rust=true typescript=true ;;
    kotlin/playback-engine/* | kotlin/playback-ui/* | kotlin/archive-engine/* | kotlin/file-engine/*) ;; # workflows of their own
    kotlin/utility-app-update/*) update=true ;;
    kotlin/utility-lang/src/test/resources/*) lang=true typescript=true ;; # shared with the TypeScript tests
    kotlin/utility-lang/*) lang=true ;;
    kotlin/utility-theme/*) theme=true ;;
    kotlin/*) json=true update=true lang=true theme=true ;; # utility-json, the wrapper and the build itself
    rust/*) rust=true ;;
    lang/*) lang=true typescript=true ;; # the shared catalogue: both languages' tests read it
    typescript/* | package.json | .github/* | specs/hindi-style.md) typescript=true ;;
  esac
done
modules=()
if $json; then modules+=(utility-json); update=true lang=true theme=true; fi
if $update; then modules+=(utility-app-update); fi
if $lang; then modules+=(utility-lang); fi
if $theme; then modules+=(utility-theme); fi
if $update || $lang || $theme; then modules+=(utility); fi
echo "kotlin=${modules[*]-}"
echo "rust=$rust"
echo "typescript=$typescript"
