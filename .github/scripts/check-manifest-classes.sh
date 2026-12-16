#!/usr/bin/env bash
# Fails when AndroidManifest.xml names an app component (".Something") that has no Kotlin or
# Java source file. Android would silently fail to start such a service or receiver.
set -euo pipefail

manifest="app/src/main/AndroidManifest.xml"
source_root="app/src/main/java/io/github/cng605568art/browser"
missing=0

while read -r name; do
  path="$source_root/${name//.//}"
  if [ ! -f "$path.kt" ] && [ ! -f "$path.java" ]; then
    echo "::error file=$manifest::The manifest declares .$name, but $path.kt does not exist"
    missing=1
  fi
done < <(grep -o 'android:name="\.[A-Za-z0-9_.]*"' "$manifest" | sed -e 's/^android:name="\.//' -e 's/"$//')

if [ "$missing" -ne 0 ]; then
  exit 1
fi
echo "check-manifest-classes: every component in the manifest has a source file"
