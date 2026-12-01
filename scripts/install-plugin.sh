#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 || ! -f "$1" || "$1" != *.jar ]]; then
    echo "Usage: $0 path/to/plugin.jar" >&2
    exit 1
fi

plugin_dir="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)/plugins"
mkdir -p -- "$plugin_dir"
destination="$plugin_dir/${1##*/}"
staged="$(mktemp -- "$plugin_dir/.install.XXXXXXXX.part")"
trap 'rm -f -- "$staged"' EXIT

cp -- "$1" "$staged"
chgrp plugingrp "$staged"
chmod 664 "$staged"
mv -T -n -- "$staged" "$destination"
if [[ -e "$staged" ]]; then
    echo "Plugin already exists: $destination" >&2
    exit 1
fi
echo "Installed $destination"
