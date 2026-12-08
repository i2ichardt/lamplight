#!/bin/bash
set -euo pipefail
OUT="$1"
AMY="$OUT/voices/amy"
RYAN="$OUT/voices/ryan"
ESPEAK="$OUT/voices/espeak-ng-data"
if [ -f "$AMY/tokens.txt" ] && [ -f "$RYAN/tokens.txt" ] && [ -d "$ESPEAK/en_dict" ]; then
  exit 0
fi
WORKDIR=$(mktemp -d)
trap 'rm -rf "$WORKDIR"' EXIT
curl -fL --retry 3 -o "$WORKDIR/amy.tar.bz2" "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-amy-medium-int8.tar.bz2"
curl -fL --retry 3 -o "$WORKDIR/ryan.tar.bz2" "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-ryan-medium-int8.tar.bz2"
mkdir -p "$WORKDIR/amy" "$WORKDIR/ryan"
tar --no-same-owner -xjf "$WORKDIR/amy.tar.bz2" -C "$WORKDIR/amy"
tar --no-same-owner -xjf "$WORKDIR/ryan.tar.bz2" -C "$WORKDIR/ryan"
rm -rf "$AMY" "$RYAN" "$ESPEAK"
mkdir -p "$AMY" "$RYAN"
amy_src=$(find "$WORKDIR/amy" -name tokens.txt -printf '%h\n' | head -1)
ryan_src=$(find "$WORKDIR/ryan" -name tokens.txt -printf '%h\n' | head -1)
cp "$amy_src"/*.onnx "$AMY/"
cp "$amy_src/tokens.txt" "$AMY/"
cp -a "$amy_src/espeak-ng-data" "$ESPEAK"
cp "$ryan_src"/*.onnx "$RYAN/"
cp "$ryan_src/tokens.txt" "$RYAN/"
