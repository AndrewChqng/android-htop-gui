#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -lt 2 ]; then
    echo "Usage: $0 <readelf-bin> <elf-file> [elf-file...]" >&2
    exit 1
fi

READELF="$1"
shift

for bin in "$@"; do
    aligns="$("$READELF" -lW "$bin" | awk '$1 == "LOAD" { print $NF }')"
    if [ -z "$aligns" ]; then
        echo "Error: no LOAD segments found in $bin" >&2
        exit 1
    fi
    for a in $aligns; do
        val=$((a))
        if [ "$val" -lt 16384 ] || [ $((val % 16384)) -ne 0 ]; then
            echo "Error: $bin has LOAD segment alignment $a (< 16384 or not 16 KB aligned)" >&2
            exit 1
        fi
    done
    if ! "$READELF" -lW "$bin" | awk '$1 == "GNU_RELRO" { found = 1 } END { exit !found }'; then
        echo "Error: $bin is missing GNU_RELRO segment" >&2
        exit 1
    fi
done
