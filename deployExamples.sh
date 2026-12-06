#!/bin/bash

set -euo pipefail

example_dir="build/examples"
target_dir="$HOME/tipi_disk/EXPANSE"
fcapi_target_dir="$target_dir/FCAPI"
mkdir -p "$target_dir" "$fcapi_target_dir"
files=()
fcapi_files=()

for file in "$example_dir"/*; do
    [ -f "$file" ] || continue
    case "$file" in
        *.bin|*.dump) continue ;;
        */FCAPI_*) fcapi_files+=("$file") ;;
        *) files+=("$file") ;;
    esac
done

if [ ${#files[@]} -eq 0 ] && [ ${#fcapi_files[@]} -eq 0 ]; then
    echo "No TIFILES files found in $example_dir" >&2
    exit 1
fi

if [ ${#files[@]} -gt 0 ]; then
    cp "${files[@]}" "$target_dir"/
fi

if [ ${#fcapi_files[@]} -gt 0 ]; then
    for file in "${fcapi_files[@]}"; do
        name=$(basename "$file")
        short="${name#FCAPI_}"
        case "$short" in
            SYSINFO) short=SYSTEST ;;          # collides with FC built-in SYSINFO
            GRAPHICSDEMO) short=GDEMO ;;       # TI filenames are limited to 10 chars
        esac
        cp "$file" "$fcapi_target_dir/$short"
    done
fi
