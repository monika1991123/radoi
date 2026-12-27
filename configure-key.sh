#!/bin/bash
set -euo pipefail
set +x
cd "$(dirname "$0")"
umask 077
read -rsp '输入 DeepSeek API 密钥（不回显） ' secret
printf '\n'
printf '%s\n' "$secret" | SSH_ORIGINAL_COMMAND=key-set /usr/bin/python3 -I -B read_issue.py --owner
unset secret
