#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
source javaenv
sha256sum -c MorningRadio.apk.sha256
python3 -I -B publish.py
