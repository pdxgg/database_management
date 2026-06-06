#!/usr/bin/env bash
set -euo pipefail

APP_HOME="$(cd "$(dirname "$0")" && pwd)"
PID_FILE="$APP_HOME/app.pid"
URL="http://127.0.0.1:9006"

mkdir -p "$APP_HOME/data" "$APP_HOME/logs"

if [[ -f "$PID_FILE" ]]; then
  PID="$(cat "$PID_FILE")"
  if kill -0 "$PID" 2>/dev/null; then
    echo "My DB App is already running (PID $PID)."
    open "$URL" >/dev/null 2>&1 || true
    exit 0
  fi
  rm -f "$PID_FILE"
fi

nohup "$APP_HOME/runtime/bin/java" \
  -cp "$APP_HOME/app/my-db-app.jar:$APP_HOME/app/lib/*" \
  com.pdx.my_db_app.MyDbAppApplication \
  --spring.config.additional-location="optional:file:$APP_HOME/config/application.yaml" \
  --app.config-dir="$APP_HOME/data" \
  >"$APP_HOME/logs/application.log" 2>&1 &

PID=$!
echo "$PID" > "$PID_FILE"

for _ in $(seq 1 60); do
  if curl -fsS "$URL" >/dev/null 2>&1; then
    echo "My DB App started: $URL"
    open "$URL" >/dev/null 2>&1 || true
    exit 0
  fi
  if ! kill -0 "$PID" 2>/dev/null; then
    echo "My DB App failed to start. Check logs/application.log." >&2
    rm -f "$PID_FILE"
    exit 1
  fi
  sleep 1
done

echo "Timed out waiting for My DB App. Check logs/application.log." >&2
exit 1
