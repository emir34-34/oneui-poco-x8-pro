#!/bin/sh
# macOS: same steps as Linux. Run in Terminal: sh update_mac.sh
cd "$(dirname "$0")" || exit 1
exec sh ./update_linux.sh
