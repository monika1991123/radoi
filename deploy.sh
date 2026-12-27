#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
test "$PWD" = /home/ec2-user/morning-radio
test -s token
mkdir -p cache
unit=morning-radio.service
sudo systemd-analyze verify "$PWD/$unit"
sudo install -m 0644 "$unit" "/etc/systemd/system/$unit"
if [[ $(systemctl show -p FragmentPath --value "$unit") == /run/systemd/transient/* ]]; then
    sudo systemctl stop "$unit"
fi
sudo systemctl daemon-reload
sudo systemctl enable "$unit"
sudo systemctl restart "$unit"
systemctl show "$unit" -p UnitFileState -p ActiveState -p FragmentPath
sudo systemd-analyze verify "$PWD"/morning-zipvoice.{service,timer}
sudo install -m 0644 morning-zipvoice.{service,timer} /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now morning-zipvoice.timer
