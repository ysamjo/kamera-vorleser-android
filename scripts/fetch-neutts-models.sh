#!/usr/bin/env bash
# Lädt die beiden gated GGUF-Gewichte von NeuTTS Mini 1 (~81 MB) von Hugging Face
# in app/src/main/assets/neutts/ (lokal gebündelt, per .gitignore außerhalb von Git).
#
# Voraussetzung:
#   1. Lizenz einmalig auf https://huggingface.co/neuphonic/neutts-mini-1 akzeptieren
#   2. HF_TOKEN=... ./scripts/fetch-neutts-models.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/app/src/main/assets/neutts"
TOKEN="${HF_TOKEN:-}"
if [[ -z "$TOKEN" && -f "$HOME/.cache/huggingface/token" ]]; then
    TOKEN="$(tr -d '[:space:]' < "$HOME/.cache/huggingface/token")"
fi
if [[ -z "$TOKEN" ]]; then
    echo "Fehlender Hugging-Face-Token. Setze HF_TOKEN=<dein_token> nach Lizenz-Akzeptanz auf:" >&2
    echo "  https://huggingface.co/neuphonic/neutts-mini-1" >&2
    exit 1
fi

mkdir -p "$OUT"
BASE="https://huggingface.co/neuphonic/neutts-mini-1/resolve/main"
for file in neutts-backbone-q8_0.gguf neutts-decoder-q8_0.gguf; do
    tmp="$OUT/$file.part"
    echo "Lade $file …"
    curl -fL --retry 3 -H "Authorization: Bearer $TOKEN" "$BASE/$file" -o "$tmp"
    mv "$tmp" "$OUT/$file"
    ls -lh "$OUT/$file"
done
echo "Fertig: NeuTTS-Mini-1-Gewichte liegen in $OUT"
