#!/bin/sh
# macOS: same steps as Linux. Run in Terminal: sh install_mac.sh
cd "$(dirname "$0")" || exit 1
exec sh ./install_linux.sh
