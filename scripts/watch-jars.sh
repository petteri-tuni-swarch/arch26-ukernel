#!/bin/bash

SOURCE="/home/ukernel"
DESTINATION="/home/ukernel/plugins"
SCRIPT="/opt/arch26/arch26-ukernel/scripts/install-plugin.sh"

mkdir -p "$DESTINATION"

inotifywait -m -e close_write,moved_to \
    --format '%f' "$SOURCE" |
while IFS= read -r filename; do
    if [[ "$filename" == *.jar ]]; then
        mv -- "$SOURCE/$filename" "$DESTINATION/"
        echo "$(date): Moved $filename"
        echo "Run: $SCRIPT $DESTINATION/$filename"
	$SCRIPT $DESTINATION/$filename
    fi
done
