# Shared by the store image scripts (sourced, not run). Needs $TMP and ImageMagick 7.

# make_phone <screenshot> <phone height> <out.png> [stroke width] [shadow]
# Draws a dark rounded body with a bezel, side buttons and a punch-hole camera.
# shadow is an ImageMagick -shadow geometry (opacity x sigma + x + y).
make_phone() {
    local src="$1" ph="$2" out="$3" stroke="${4:-3}" shadow="${5:-55x22+0+18}"
    local b=$(( ph * 16 / 1000 ))                  # bezel
    local sh=$(( ph - 2 * b ))
    local sw=$(( sh * 1080 / 2400 ))
    local pw=$(( sw + 2 * b ))
    local rb=$(( pw * 12 / 100 ))                   # body corner radius
    local rs=$(( rb - b ))                          # screen corner radius
    local btn=$(( b / 3 + 2 ))                      # how far buttons stick out
    local cam_r=$(( sw * 13 / 1000 + 2 ))
    local cam_y=$(( b + sh * 125 / 10000 ))

    magick -size "${sw}x${sh}" xc:black -fill white \
        -draw "roundrectangle 0,0,$((sw - 1)),$((sh - 1)),$rs,$rs" "$TMP/mask.png"

    magick "$src" -resize "${sw}x${sh}!" "$TMP/mask.png" \
        -alpha off -compose CopyOpacity -composite "$TMP/screen.png"

    # Body is drawn `btn` px wider so the buttons on the right edge fit.
    magick -size "$((pw + btn))x${ph}" xc:none \
        -fill '#2A2A2E' \
        -draw "roundrectangle $pw,$((ph * 18 / 100)),$((pw + btn - 1)),$((ph * 24 / 100)),3,3" \
        -draw "roundrectangle $pw,$((ph * 29 / 100)),$((pw + btn - 1)),$((ph * 40 / 100)),3,3" \
        -fill '#101012' -stroke '#45454B' -strokewidth "$stroke" \
        -draw "roundrectangle 1,1,$((pw - 2)),$((ph - 2)),$rb,$rb" \
        "$TMP/screen.png" -stroke none -geometry "+$b+$b" -compose over -composite \
        -fill black -draw "circle $((pw / 2)),$cam_y $((pw / 2 + cam_r)),$cam_y" \
        \( +clone -background black -shadow "$shadow" \) +swap \
        -background none -layers merge +repage \
        "$out"
}

# Latin fonts have no CJK glyphs, so Chinese/Japanese/Korean need their own.
# font_for <locale> [bold|regular]
font_for() {
    local weight="${2:-bold}" cjk=""
    case "$1" in
        zh-TW|zh-HK) cjk=Noto-Sans-CJK-TC ;;
        zh*)         cjk=Noto-Sans-CJK-SC ;;
        ja*)         cjk=Noto-Sans-CJK-JP ;;
        ko*)         cjk=Noto-Sans-CJK-KR ;;
    esac
    if [[ -n "$cjk" ]]; then
        [[ "$weight" == bold ]] && echo "$cjk-Bold" || echo "$cjk"
    else
        [[ "$weight" == bold ]] && echo Noto-Sans-Bold || echo Noto-Sans-Regular
    fi
}
