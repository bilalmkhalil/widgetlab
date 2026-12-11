#!/usr/bin/env bash
# Copies the parts of ColorOS that make the live blur, so they can be studied on the computer.
# Read-only: it only reads from the phone and changes nothing on it. No root needed.
#
# Usage:  tools/pull-coloros-blur.sh [output-folder]      (default: coloros-dump)
# Needs:  the phone connected with USB debugging or Wireless debugging (Developer options).
#
# The copied files are OPPO's code: keep them to yourself, don't commit or share them.

set -u
OUT="${1:-coloros-dump}"
ADB="${ADB:-$(command -v adb || echo "$HOME/Android/Sdk/platform-tools/adb")}"

if ! "$ADB" get-state >/dev/null 2>&1; then
    echo "No phone found. Turn on USB debugging or Wireless debugging, connect, and run this again."
    exit 1
fi

mkdir -p "$OUT/info" "$OUT/framework" "$OUT/lib" "$OUT/bin" "$OUT/apps"

# Files in folder $1 whose names match regex $2, copied into $3.
pull_matching() {
    local dir="$1" pattern="$2" dest="$3" f
    for f in $("$ADB" shell "ls $dir 2>/dev/null" | tr -d '\r' | grep -E "$pattern"); do
        "$ADB" pull "$dir/$f" "$dest/" >/dev/null && echo "  $dir/$f"
    done
}

echo "1/5  System settings for blur and rendering"
"$ADB" shell getprop | tr -d '\r' > "$OUT/info/getprop.txt"
grep -iE "blur|unirender|altair|composeuni|hwui|renderengine|skia|wallpaper" "$OUT/info/getprop.txt" \
    > "$OUT/info/blur-props.txt"
"$ADB" shell service list | tr -d '\r' > "$OUT/info/services.txt"
"$ADB" shell pm list packages -f | tr -d '\r' > "$OUT/info/packages.txt"

echo
echo "2/5  Open your home screen so the 'Others' folder and a WidgetLab widget are visible."
read -r -p "     Press Enter when it's on screen... " _
"$ADB" shell dumpsys SurfaceFlinger | tr -d '\r' > "$OUT/info/surfaceflinger-home.txt"
"$ADB" exec-out screencap -p > "$OUT/info/home.png"
echo "     Now open the 'Others' folder (so its blur covers the screen)."
read -r -p "     Press Enter when it's open... " _
"$ADB" shell dumpsys SurfaceFlinger | tr -d '\r' > "$OUT/info/surfaceflinger-folder.txt"
"$ADB" exec-out screencap -p > "$OUT/info/folder-open.png"
"$ADB" shell dumpsys wallpaper | tr -d '\r' > "$OUT/info/wallpaper.txt"

echo
echo "3/5  Framework code (Java side: RenderNode, RemoteViews, blur service)"
pull_matching /system/framework '^(framework.*|services|oplus.*)\.jar$' "$OUT/framework"
pull_matching /system_ext/framework '^(oplus.*|.*blur.*|.*render.*)\.jar$' "$OUT/framework"

echo "4/5  Native graphics code (HWUI render thread, SurfaceFlinger, blur shaders)"
pull_matching /system/lib64 '^(libhwui|libgui|libsurfaceflinger.*|librenderengine.*|.*blur.*|.*unirender.*|.*altair.*)\.so$' "$OUT/lib"
pull_matching /system_ext/lib64 '(blur|render|surfaceflinger|hwui|unirender|altair|composeuni)' "$OUT/lib"
"$ADB" pull /system/bin/surfaceflinger "$OUT/bin/" >/dev/null && echo "  /system/bin/surfaceflinger"

echo "5/5  System apps that take part in blur (blur service, wallpaper, UI)"
grep -iE "blur|wallpaper|unirender|altair|posteffect|com\.android\.systemui=" "$OUT/info/packages.txt" |
    sed -E 's/^package:(.*\.apk)=.*/\1/' | while read -r apk; do
        "$ADB" pull "$apk" "$OUT/apps/$(basename "$(dirname "$apk")").apk" >/dev/null && echo "  $apk"
    done

echo
du -sh "$OUT" | awk '{print "Done: " $1 " in " $2}'
