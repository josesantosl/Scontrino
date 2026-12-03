#!/usr/bin/env bash
# Build store screenshots: caption + generic phone frame on a gradient background.
#
# Usage: scripts/frame_screenshots.sh [locale ...]     (default: every captions file)
#
# Input
#   fastlane/screenshots/raw/<locale>/*.png      raw device captures (1080x2400)
#   fastlane/screenshots/captions/<locale>.txt   one line per output image, in order:
#       source.png | Caption text
#       a.png+b.png | Caption text                (two phones side by side)
#       source.png | Caption text | Note          (smaller line under the caption)
#   A source can point to another locale's capture: ../en-GB/2.png
#   Blank lines and lines starting with '#' are ignored.
#
# Output
#   fastlane/metadata/android/<locale>/images/phoneScreenshots/01.png, 02.png, ...
#   1080x1920 (9:16), which satisfies Play's "long side <= 2x short side" rule.
#   Then rebuilds the feature graphic for the same locales (scripts/feature_graphic.sh),
#   so it always shows the current receipts list capture.
#
# Env overrides: CAPTION_POS=top|bottom  FONT  BG_TOP  BG_BOTTOM  TEXT_COLOR  NOTE_COLOR
#                FEATURE_GRAPHIC=0  skip the feature graphic
# (FONT defaults to Noto Sans Bold, or Noto Sans CJK Bold for zh/ja/ko.)
#
# Requires ImageMagick 7 (`magick`).

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SHOTS="$ROOT/fastlane/screenshots"

CAPTION_POS="${CAPTION_POS:-top}"
FONT_OVERRIDE="${FONT:-}"   # empty = pick per locale (see font_for)
BG_TOP="${BG_TOP:-#4F378B}"
BG_BOTTOM="${BG_BOTTOM:-#141218}"
TEXT_COLOR="${TEXT_COLOR:-#FFFFFF}"
NOTE_COLOR="${NOTE_COLOR:-#D0BCFF}"

W=1080             # canvas
H=1920
CAPTION_H=360      # band reserved for the caption
MARGIN=60          # space between phone and the far canvas edge

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

# make_phone, font_for
source "$ROOT/scripts/lib_phone.sh"

# build_one <sources> <caption> <note> <out.png>
build_one() {
    local sources="$1" caption="$2" note="$3" out="$4"
    local cap_y phone_y
    if [[ "$CAPTION_POS" == bottom ]]; then
        cap_y=$(( H - CAPTION_H )); phone_y=$MARGIN
    else
        cap_y=0; phone_y=$CAPTION_H
    fi
    local avail=$(( H - CAPTION_H - MARGIN ))

    magick -size "${W}x${H}" "gradient:$BG_TOP-$BG_BOTTOM" "$TMP/canvas.png"

    magick -background none -fill "$TEXT_COLOR" -font "$FONT" -pointsize 64 \
        -size "$((W - 2 * 80))x" -gravity center "caption:$caption" "$TMP/caption.png"
    if [[ -n "$note" ]]; then
        magick -background none -fill "$NOTE_COLOR" -font "$FONT" -pointsize 38 \
            -size "$((W - 2 * 80))x" -gravity center "caption:$note" "$TMP/note.png"
        magick "$TMP/caption.png" -size 1x18 xc:none "$TMP/note.png" \
            -background none -gravity center -append "$TMP/caption.png"
    fi
    magick "$TMP/canvas.png" "$TMP/caption.png" -gravity north \
        -geometry "+0+$(( cap_y + (CAPTION_H - $(magick identify -format %h "$TMP/caption.png")) / 2 ))" \
        -composite "$TMP/canvas.png"

    IFS='+' read -r -a files <<< "$sources"
    if (( ${#files[@]} == 1 )); then
        make_phone "${files[0]}" $(( avail - 20 )) "$TMP/p1.png"
        magick "$TMP/canvas.png" "$TMP/p1.png" -gravity north -geometry "+0+$phone_y" \
            -composite "$out"
    elif (( ${#files[@]} == 2 )); then
        # Two smaller phones side by side without overlapping, the right one lower.
        # Phone width is ~0.4675 * height, so size them from the available width.
        local side=30 gap=24 stagger=160 ph
        ph=$(( (W - 2 * side - gap) / 2 * 10000 / 4800 ))
        make_phone "${files[0]}" "$ph" "$TMP/p1.png"
        make_phone "${files[1]}" "$ph" "$TMP/p2.png"
        # -shadow pads the image by 2*sigma (22) on each side; cancel that out.
        local x=$(( side - 44 ))
        magick "$TMP/canvas.png" \
            "$TMP/p1.png" -gravity northwest -geometry "+$x+$(( phone_y + 20 ))" -composite \
            "$TMP/p2.png" -gravity northeast -geometry "+$x+$(( phone_y + 20 + stagger ))" -composite \
            "$out"
    else
        echo "  ! more than two sources: $sources" >&2; return 1
    fi
}

process_locale() {
    local locale="$1"
    local captions="$SHOTS/captions/$locale.txt"
    local raw="$SHOTS/raw/$locale"
    local out_dir="$ROOT/fastlane/metadata/android/$locale/images/phoneScreenshots"
    FONT="${FONT_OVERRIDE:-$(font_for "$locale")}"

    [[ -f "$captions" ]] || { echo "No captions file: $captions" >&2; return 1; }
    [[ -d "$raw" ]] || { echo "[$locale] no raw captures in $raw, skipped"; return 0; }
    mkdir -p "$out_dir"
    # Only remove what this script generates (NN.png).
    find "$out_dir" -maxdepth 1 -name '[0-9][0-9].png' -delete

    echo "[$locale]"
    local n=0 line src rest cap note paths missing f
    while IFS= read -r line || [[ -n "$line" ]]; do
        [[ -z "${line// }" || "$line" == \#* ]] && continue
        src="$(echo "${line%%|*}" | xargs)"
        rest="${line#*|}"
        cap="$(echo "${rest%%|*}" | sed 's/^ *//; s/ *$//')"
        note=""
        [[ "$rest" == *"|"* ]] && note="$(echo "${rest#*|}" | sed 's/^ *//; s/ *$//')"

        paths=""; missing=0
        IFS='+' read -r -a parts <<< "$src"
        for f in "${parts[@]}"; do
            [[ -f "$raw/$f" ]] || { echo "  ! missing $raw/$f, skipped" >&2; missing=1; }
            paths+="${paths:++}$raw/$f"
        done
        (( missing )) && continue

        n=$(( n + 1 ))
        local name; name="$(printf '%02d.png' "$n")"
        build_one "$paths" "$cap" "$note" "$out_dir/$name"
        echo "  $name  <- $src"
    done < "$captions"
}

if (( $# )); then
    locales=("$@")
else
    locales=()
    for f in "$SHOTS"/captions/*.txt; do locales+=("$(basename "$f" .txt)"); done
fi
for l in "${locales[@]}"; do process_locale "$l"; done

if [[ "${FEATURE_GRAPHIC:-1}" != 0 ]]; then
    echo "[feature graphic]"
    bash "$ROOT/scripts/feature_graphic.sh" "${locales[@]}" \
        || echo "  ! feature graphic not rebuilt (see above)" >&2
fi
