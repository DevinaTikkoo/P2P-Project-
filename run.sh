#!/bin/sh
set -e
if [ "$#" -ne 1 ]; then
    echo "Usage: sh run.sh <peerID>"
    exit 1
fi
mkdir -p "$1"
java -cp out peerProcess "$1"