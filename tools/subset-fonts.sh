#!/usr/bin/env bash
# Regenerates the trimmed Inter fonts bundled in the APK from the full originals in fonts-src/.
# Requires fonttools (pip install fonttools). Coverage: Basic Latin, Latin-1, Latin Extended-A/B,
# Greek, Cyrillic (+Supplement), Vietnamese, general punctuation, currency. Any other script
# (CJK, Arabic, ...) falls back to the system font automatically.
set -euo pipefail
cd "$(dirname "$0")/.."
UNICODES="U+0020-007E,U+00A0-024F,U+0370-03FF,U+0400-04FF,U+1EA0-1EF9,U+2010-205E,U+20A0-20BF,U+2122,U+2190-2193,U+2212,U+25CF"
for w in regular bold; do
  pyftsubset "fonts-src/inter_$w.ttf" \
    --unicodes="$UNICODES" \
    --layout-features='kern,liga,calt,ccmp,locl,mark,mkmk,rlig,clig,case,tnum' \
    --no-hinting --name-IDs='*' --notdef-outline \
    --output-file="src/main/res/font/inter_$w.ttf"
done
