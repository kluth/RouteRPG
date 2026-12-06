#!/usr/bin/env bash
# Robolectric 4.14.1 runtimes: all tests use API 34; API 35 supplies compile-time resources.
set -euo pipefail

dir=${1:?Pass the flat Robolectric SDK directory}
base=https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented
mkdir -p -- "$dir"
part=
trap 'if [[ -n $part ]]; then rm -f -- "$part"; fi' EXIT

verify() { printf '%s  %s\n' "$1" "$2" | sha256sum --check --status; }

fetch() {
  local version=$1 sha=$2 name target
  name=android-all-instrumented-$version.jar
  target=$dir/$name
  if [[ -f $target ]] && verify "$sha" "$target"; then
    return
  fi
  part=$(mktemp "$dir/.part.XXXXXXXX")
  curl --fail --silent --show-error --proto '=https' --connect-timeout 10 \
    --max-time 100 --retry 4 --retry-max-time 180 \
    --output "$part" "$base/$version/$name"
  if ! verify "$sha" "$part"; then
    printf 'Robolectric SDK checksum mismatch: %s\n' "$name" >&2
    exit 1
  fi
  mv -fT -- "$part" "$target"
  part=
}

fetch 14-robolectric-10818077-i7 3fdac2d463f431c6b8d83b9d0ca739e795de75fffedee648c6761bd4bd864701
fetch 15-robolectric-12650502-i7 33c2d7cc4186d4605269d5d411fa1818972c5b30a9f70bfbbd3d430b076af52f
