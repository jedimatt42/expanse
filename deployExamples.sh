#!/bin/bash

set -euo pipefail

example_dir="build/examples"
target_dir="$HOME/tipi_disk/EXPANSE"
mkdir -p $target_dir
files=()

for file in "$example_dir"/*; do
    [ -f "$file" ] || continue
    case "$file" in
        *.bin|*.dump) continue ;;
    esac
    files+=("$file")
done

if [ ${#files[@]} -eq 0 ]; then
    echo "No TIFILES files found in $example_dir" >&2
    exit 1
fi

cp "${files[@]}" "$target_dir"/
