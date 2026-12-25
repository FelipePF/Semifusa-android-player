#!/usr/bin/env bash
# Regenerates trimmed bundled fonts (Inter, Space Grotesk, Silkscreen) from fonts-src/.
# Requires fonttools (pip install fonttools).
# Coverage: Basic Latin, Latin-1, Latin Extended-A/B (PT/EN/ES/IT/FR/DE/HR), Cyrillic (RU),
# general punctuation, currency, arrows & math/UI symbols. Any other script falls back to system font.
set -euo pipefail
cd "$(dirname "$0")/.."
UNICODES="U+0020-007E,U+00A0-024F,U+0400-04FF,U+2010-205E,U+20A0-20BF,U+2122,U+2190-2193,U+21C4,U+2212,U+25CF"

for family in inter space_grotesk silkscreen; do
  for w in regular bold; do
    src="fonts-src/${family}_${w}.ttf"
    dst="src/main/res/font/${family}_${w}.ttf"
    if [ -f "$src" ]; then
      pyftsubset "$src" \
        --unicodes="$UNICODES" \
        --layout-features='kern,liga,calt,ccmp,locl,mark,mkmk,rlig,clig,case,tnum' \
        --no-hinting --name-IDs='*' --notdef-outline \
        --output-file="$dst"
    fi
  done
done
