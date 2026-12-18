#!/usr/bin/env bash
# 가장 최근 navi-osm-* Release에서 한국 OSM 원본을 내려받는다.  사용: latest_osm.sh OUT_FILE
set -euo pipefail
TAG=$(gh release list -R "$GITHUB_REPOSITORY" -L 50 --json tagName -q '.[].tagName' | grep '^navi-osm-' | sort | tail -1)
echo "using $TAG"
gh release download "$TAG" -R "$GITHUB_REPOSITORY" -p south-korea-latest.osm.pbf -O "$1" --clobber
echo "$TAG" > "$1.tag"
