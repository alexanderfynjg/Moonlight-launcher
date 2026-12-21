#!/usr/bin/env bash
# Usage: bash moonlight.sh /path/to/moonlight.jar 1.21.11
set -euo pipefail
die() { echo "STOP: $*" >&2; exit 1; }
[ $# -eq 2 ] || die "usage: bash moonlight.sh your-mod.jar minecraft-version"
[ -f "$1" ] || die "jar not found: $1"
JAR=$(realpath "$1"); VER=$2

if [ ! -d minevex-launcher ]; then
  pkg install -y git gh
  gh auth status >/dev/null 2>&1 || gh auth login
  gh repo fork kervvsacer-eng/minevex-launcher --clone -- --depth=1
fi
cd minevex-launcher
git checkout -B moonlight

# 1. Swap the Minevex jar for this Minecraft version (same filename)
found=0
while IFS= read -r f; do
  case "${f##*/}" in *"$VER"[!0-9]*) cp "$JAR" "$f"; echo "replaced $f"; found=1;; esac
done < <(git ls-files | grep -i 'minevex[^/]*\.jar$' || true)
[ $found -eq 1 ] || echo "WARNING: no Minevex jar for $VER replaced. It may be built from source."

# 2. Rename the visible app name (credits and LICENSE stay untouched)
git ls-files | grep -E 'res/values[^/]*/strings\.xml$' | while IFS= read -r f; do
  sed -i -E '/copyright|credit|license/I! s/Minevex/Moonlight/g' "$f"
done

# 3. Theme colors and icon
MAN=$(git ls-files | grep 'src/main/AndroidManifest\.xml$' | grep -iE '(^|/)(app|android|mobile)' | head -1 || true)
if [ -n "$MAN" ]; then
  RES="$(dirname "$MAN")/res"; mkdir -p "$RES/values" "$RES/drawable"
  cat > "$RES/values/moonlight_colors.xml" <<'XML'
<resources>
    <color name="moon_night">#0B1026</color>
    <color name="moon_accent">#A9B8FF</color>
    <color name="moon_silver">#E8ECFF</color>
</resources>
XML
  cat > "$RES/drawable/ic_moonlight.xml" <<'XML'
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#0B1026" android:pathData="M0,0h108v108h-108z"/>
    <path android:fillColor="#E8ECFF" android:pathData="M62,28 A28,28 0 1,0 80,70 A22,22 0 0,1 62,28 Z"/>
</vector>
XML
  sed -i -E 's#android:(icon|roundIcon)="[^"]*"#android:\1="@drawable/ic_moonlight"#g' "$MAN"
else
  echo "WARNING: Android manifest not found, theme skipped."
fi

git status --short
echo "Done. Nothing has been pushed. Check the changes with: git diff"
