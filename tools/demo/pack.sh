#!/usr/bin/env bash
# Shrinks the captures and prints them into the job log as base64, between two markers.
set -euo pipefail
cd "$1"
for f in sweep review trim; do
  [ -s "$f.mp4" ] && ffmpeg -loglevel error -y -i "$f.mp4" -vf "fps=30,scale=540:-2" -c:v libx264 -crf 27 -pix_fmt yuv420p -an "$f.small.mp4" && mv "$f.small.mp4" "$f.mp4"
done
for f in *.png; do
  ffmpeg -loglevel error -y -i "$f" -q:v 2 "${f%.png}.jpg" && rm "$f"
done
echo "-----BEGIN DEMO-----"
tar czf - . | base64 -w 200
echo "-----END DEMO-----"
