#!/usr/bin/env bash
SCRIPT_HOME="$(cd "$(dirname "$0")" && pwd)"
"$SCRIPT_HOME/start.sh"
STATUS=$?
if [[ $STATUS -ne 0 ]]; then
  echo
  read -r -p "Press Enter to close..."
fi
exit $STATUS
