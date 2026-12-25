#!/usr/bin/env bash
# Renders every diagram in light and dark. Needs Playwright with Chromium and the Inter font.
cd "$(dirname "$0")"
for page in *.html; do
  height=$(grep -o 'data-h="[0-9]*"' "$page" | tr -dc 0-9)
  node still.cjs "$page" "../media/${page%.html}" "1600x$height" &
done
wait
