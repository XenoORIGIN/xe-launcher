#!/usr/bin/env bash
# Fetches the app's fonts (OFL, from github.com/google/fonts) and makes static weights of the variable Anuphan.
# Run from the repo root: bash tools/fonts.sh
set -euo pipefail
src="https://raw.githubusercontent.com/google/fonts/main/ofl"
work="$(mktemp -d)"
res="app/src/main/res/font"
lic="app/src/main/assets/licenses"
mkdir -p "$res" "$lic"
curl -sSfL -o "$work/anuphan.ttf" "$src/anuphan/Anuphan%5Bwght%5D.ttf"
curl -sSfL -o "$lic/OFL-Anuphan.txt" "$src/anuphan/OFL.txt"
curl -sSfL -o "$res/trirong_medium.ttf" "$src/trirong/Trirong-Medium.ttf"
curl -sSfL -o "$res/trirong_semibold.ttf" "$src/trirong/Trirong-SemiBold.ttf"
curl -sSfL -o "$lic/OFL-Trirong.txt" "$src/trirong/OFL.txt"
for w in 400:regular 500:medium 600:semibold; do
  python3 -m fontTools.varLib.instancer "$work/anuphan.ttf" "wght=${w%%:*}" --static -q -o "$res/anuphan_${w##*:}.ttf"
done
echo "fonts written to $res"
