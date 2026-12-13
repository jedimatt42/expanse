#!/bin/bash

set -euo pipefail

example_dir="build/examples"
tipi_dir="${TIPI_DIR:-$HOME/tipi_disk}"

# Trim trailing slashes so paths can be joined with a single /
while [[ $tipi_dir == */ ]]; do tipi_dir=${tipi_dir%/}; done

# A TIPI_DIR like [user@]host:path refers to a remote TIPI, copied with ssh/scp.
remote_host=""
if [[ $tipi_dir =~ ^([^:/]+):(.*)$ ]]; then
    remote_host=${BASH_REMATCH[1]}
    tipi_dir=${BASH_REMATCH[2]}
    [ -z "$tipi_dir" ] && tipi_dir='~'
    while [[ $tipi_dir == */ ]]; do tipi_dir=${tipi_dir%/}; done
fi

target_dir="$tipi_dir/EXPANSE"
fcapi_target_dir="$target_dir/FCAPI"

# Quote a remote path for the remote shell, keeping a leading ~ expandable.
remote_quote() {
    case "$1" in
        '~/'*) printf "~/'%s'" "${1#\~/}" ;;
        *) printf "'%s'" "$1" ;;
    esac
}

# copy_to DIR FILE [NAME]: copy FILE into DIR, optionally renamed to NAME
copy_to() {
    local dir=$1 file=$2 name=${3:-$(basename "$2")}
    if [ -n "$remote_host" ]; then
        scp -p "$file" "$remote_host:$dir/$name"
    else
        cp "$file" "$dir/$name"
    fi
}

if [ -n "$remote_host" ]; then
    ssh "$remote_host" "mkdir -p $(remote_quote "$target_dir") $(remote_quote "$fcapi_target_dir")"
else
    mkdir -p "$target_dir" "$fcapi_target_dir"
fi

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

for file in "${files[@]}"; do
    copy_to "$target_dir" "$file"
done

for file in "${fcapi_files[@]}"; do
    name=$(basename "$file")
    short="${name#FCAPI_}"
    case "$short" in
        SYSINFO) short=SYSTEST ;;          # collides with FC built-in SYSINFO
        GRAPHICSDEMO) short=GDEMO ;;       # TI filenames are limited to 10 chars
    esac
    copy_to "$fcapi_target_dir" "$file" "$short"
done
