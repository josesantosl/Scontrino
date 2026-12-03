#!/usr/bin/env bash
# Build the Play feature graphic (1024x500): app name + headline + subline on the
# left, the receipts list in a phone on the right, on the store gradient.
#
# Usage: scripts/feature_graphic.sh [locale ...]     (default: every locale in the texts file)
#
# Input
#   fastlane/screenshots/feature_graphic.txt   locale | headline | subline   (\n = line break)
#   fastlane/screenshots/raw/<locale>/1.png    receipts list capture (1080x2400)
#   app/src/main/res/drawable-xxxhdpi/ic_launcher_logo.png
#
# Output
#   fastlane/metadata/android/<locale>/images/featureGraphic.png   (24-bit PNG, no alpha)
#
# Requires ImageMagick 7 (`magick`).

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SHOTS="$ROOT/fastlane/screenshots"
TEXTS="$SHOTS/feature_graphic.txt"
LOGO="$ROOT/app/src/main/res/drawable-xxxhdpi/ic_launcher_logo.png"

BG_TOP="#4F378B"
BG_BOTTOM="#141218"
TEXT_COLOR="#FFFFFF"
NOTE_COLOR="#D0BCFF"

W=1024
H=500
X=62               # left edge of the text block
TEXT_MAX_W=470     # the phone starts at x=560
PHONE_X=560
PHONE_Y=36
PHONE_H=700        # taller than the canvas: the phone runs off the bottom
HEADLINE_PT=40
SUBLINE_PT=20
GAP_LOGO=34        # logo -> headline
GAP_SUB=40         # headline -> subline

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

# make_phone, font_for
source "$ROOT/scripts/lib_phone.sh"

# The app name in white, without the card and without the "$ € £" line.
# In the logo the lettering is a cut-out in a white card, so invert the alpha
# inside the card.
make_name() {
    local width="$1" out="$2"
    magick "$LOGO" -trim +repage "$TMP/logo_card.png"
    local w h i=8
    w=$(magick identify -format %w "$TMP/logo_card.png")
    h=$(magick identify -format %h "$TMP/logo_card.png")
    # Inset so the card's anti-aliased border does not show up as an outline.
    magick "$TMP/logo_card.png" -alpha extract -negate \
        \( -size "${w}x${h}" xc:black -fill white \
           -draw "roundrectangle $i,$i,$((w - 1 - i)),$((h - 1 - i)),20,20" \) \
        -compose multiply -composite "$TMP/logo_mask.png"
    # In the trimmed xxxhdpi logo (272x113) the name ends at row 71 and the
    # currency line starts at row 75; cut in the gap. Recheck if the logo changes.
    magick "$TMP/logo_mask.png" -crop "${w}x73+0+0" +repage \
        -background black -extent "${w}x${h}" "$TMP/logo_mask.png"
    magick -size "${w}x${h}" xc:white "$TMP/logo_mask.png" \
        -alpha off -compose CopyOpacity -composite \
        -trim +repage -resize "${width}x" "$out"
}

# text_block <font> <pointsize> <colour> <text> <out>
# Renders left-aligned text trimmed to its ink, shrinking the font until it fits
# TEXT_MAX_W (long German or French lines).
text_block() {
    local font="$1" pt="$2" colour="$3" text="$4" out="$5"
    while :; do
        magick -background none -fill "$colour" -font "$font" -pointsize "$pt" \
            -gravity northwest "label:$text" -trim +repage "$out"
        (( $(magick identify -format %w "$out") <= TEXT_MAX_W || pt <= 12 )) && break
        pt=$(( pt - 1 ))
    done
}

build_one() {
    local locale="$1" headline="$2" subline="$3"
    local raw="$SHOTS/raw/$locale/1.png"
    local out_dir="$ROOT/fastlane/metadata/android/$locale/images"
    [[ -f "$raw" ]] || { echo "  ! [$locale] missing $raw, skipped" >&2; return 0; }
    mkdir -p "$out_dir"

    local bold regular
    bold="$(font_for "$locale" bold)"
    regular="$(font_for "$locale" regular)"

    make_name 280 "$TMP/name.png"
    text_block "$bold" "$HEADLINE_PT" "$TEXT_COLOR" "$headline" "$TMP/headline.png"
    text_block "$regular" "$SUBLINE_PT" "$NOTE_COLOR" "$subline" "$TMP/subline.png"
    make_phone "$raw" "$PHONE_H" "$TMP/phone.png" 2 55x18+0+12

    # Name centred over the headline; the whole block centred vertically.
    local nw nh hw hh sh name_x name_y head_y sub_y
    nw=$(magick identify -format %w "$TMP/name.png")
    nh=$(magick identify -format %h "$TMP/name.png")
    hw=$(magick identify -format %w "$TMP/headline.png")
    hh=$(magick identify -format %h "$TMP/headline.png")
    sh=$(magick identify -format %h "$TMP/subline.png")
    name_x=$(( X + (hw - nw) / 2 ))
    (( name_x < X )) && name_x=$X
    name_y=$(( (H - (nh + GAP_LOGO + hh + GAP_SUB + sh)) / 2 ))
    head_y=$(( name_y + nh + GAP_LOGO ))
    sub_y=$(( head_y + hh + GAP_SUB ))

    magick -size "${W}x${H}" "gradient:$BG_TOP-$BG_BOTTOM" \
        "$TMP/name.png" -geometry "+$name_x+$name_y" -composite \
        "$TMP/headline.png" -geometry "+$X+$head_y" -composite \
        "$TMP/subline.png" -geometry "+$X+$sub_y" -composite \
        "$TMP/phone.png" -geometry "+$PHONE_X+$PHONE_Y" -composite \
        -alpha off -depth 8 "$out_dir/featureGraphic.png"
    echo "  [$locale] $out_dir/featureGraphic.png"
}

[[ -f "$TEXTS" ]] || { echo "No texts file: $TEXTS" >&2; exit 1; }
wanted=" $* "
found=0
while IFS= read -r line || [[ -n "$line" ]]; do
    [[ -z "${line// }" || "$line" == \#* ]] && continue
    IFS='|' read -r locale headline subline <<< "$line"
    locale="$(echo "$locale" | xargs)"
    headline="$(echo "$headline" | sed 's/^ *//; s/ *$//')"
    subline="$(echo "$subline" | sed 's/^ *//; s/ *$//')"
    if (( $# )) && [[ "$wanted" != *" $locale "* ]]; then continue; fi
    found=1
    build_one "$locale" "$headline" "$subline"
done < "$TEXTS"
(( found )) || { echo "No matching locales in $TEXTS" >&2; exit 1; }
