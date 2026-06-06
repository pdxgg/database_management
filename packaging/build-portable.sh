#!/usr/bin/env bash
set -euo pipefail

PROJECT_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RELEASE_ROOT="$PROJECT_ROOT/release"
CACHE_ROOT="$PROJECT_ROOT/packaging/cache"
TARGET="${1:-all}"
APP_VERSION="${APP_VERSION:-0.0.1}"
WINDOWS_JRE_URL="${WINDOWS_JRE_URL:-https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jre/hotspot/normal/eclipse}"
LOCAL_WINDOWS_JDK="$PROJECT_ROOT/jdk/openjdk-21_windows-x64_bin.zip"
LOCAL_MACOS_X64_JDK="$PROJECT_ROOT/jdk/openjdk-21_macos-x64_bin.tar.gz"
LOCAL_MACOS_ARM64_JDK="$PROJECT_ROOT/jdk/openjdk-21_macos-aarch64_bin.tar.gz"

log() {
  printf '\n[%s] %s\n' "$(date '+%H:%M:%S')" "$1" >&2
}

require_command() {
  command -v "$1" >/dev/null 2>&1 || {
    echo "Missing required command: $1" >&2
    exit 1
  }
}

prepare_application() {
  log "Building Vue frontend"
  (cd "$PROJECT_ROOT/frontend" && npm run build)

  log "Building application JAR, running tests, and collecting runtime libraries"
  (cd "$PROJECT_ROOT" && mvn clean test jar:jar dependency:copy-dependencies \
    -DincludeScope=runtime \
    -DoutputDirectory=target/portable-lib)

  APP_JAR="$(find "$PROJECT_ROOT/target" -maxdepth 1 -type f -name 'my_db_app-*.jar' ! -name '*.original' | head -1)"
  if [[ -z "${APP_JAR:-}" ]]; then
    echo "Spring Boot JAR was not generated." >&2
    exit 1
  fi
}

prepare_common_directory() {
  local destination="$1"
  rm -rf "$destination"
  mkdir -p "$destination/app/lib" "$destination/config" "$destination/data" "$destination/logs" "$destination/runtime"
  cp "$APP_JAR" "$destination/app/my-db-app.jar"
  cp "$PROJECT_ROOT"/target/portable-lib/*.jar "$destination/app/lib/"
  cp "$PROJECT_ROOT/packaging/templates/application-portable.yaml" "$destination/config/application.yaml"
  cp "$PROJECT_ROOT/packaging/templates/PORTABLE-README.txt" "$destination/README.txt"
}

download_windows_jre() {
  local archive="$CACHE_ROOT/windows-x64-jre21.zip"
  if [[ -f "$LOCAL_WINDOWS_JDK" ]]; then
    printf '%s' "$LOCAL_WINDOWS_JDK"
    return
  fi
  if [[ ! -f "$archive" ]]; then
    mkdir -p "$CACHE_ROOT"
    log "Downloading Windows x64 JRE 21"
    curl -fL --retry 3 --retry-delay 2 "$WINDOWS_JRE_URL" -o "$archive"
  fi
  printf '%s' "$archive"
}

build_windows_x64() {
  local name="my-db-app-${APP_VERSION}-windows-x64"
  local destination="$RELEASE_ROOT/$name"
  local archive="$RELEASE_ROOT/$name.zip"
  local jre_archive
  local extract_root="$RELEASE_ROOT/.windows-jre"

  prepare_common_directory "$destination"
  jre_archive="$(download_windows_jre)"
  rm -rf "$extract_root"
  mkdir -p "$extract_root"
  unzip -q "$jre_archive" -d "$extract_root"
  local jre_root
  jre_root="$(find "$extract_root" -mindepth 1 -maxdepth 1 -type d | head -1)"
  if [[ -z "$jre_root" || ! -f "$jre_root/bin/java.exe" ]]; then
    echo "Downloaded Windows JRE archive has an unexpected layout." >&2
    exit 1
  fi
  cp -R "$jre_root/." "$destination/runtime/"
  rm -rf "$extract_root"

  cp "$PROJECT_ROOT/packaging/templates/windows/start.bat" "$destination/start.bat"
  cp "$PROJECT_ROOT/packaging/templates/windows/stop.bat" "$destination/stop.bat"
  mkdir -p "$destination/scripts"
  cp "$PROJECT_ROOT/packaging/templates/windows/start.ps1" "$destination/scripts/start.ps1"
  cp "$PROJECT_ROOT/packaging/templates/windows/stop.ps1" "$destination/scripts/stop.ps1"

  rm -f "$archive"
  (cd "$RELEASE_ROOT" && zip -qr "$archive" "$name")
  log "Created $archive"
}

build_macos() {
  local architecture="$1"
  local jdk_archive="$2"
  if [[ ! -f "$jdk_archive" ]]; then
    echo "Missing macOS $architecture JDK archive: $jdk_archive" >&2
    exit 1
  fi

  local name="my-db-app-${APP_VERSION}-macos-${architecture}"
  local destination="$RELEASE_ROOT/$name"
  local archive="$RELEASE_ROOT/$name.zip"
  local extract_root="$RELEASE_ROOT/.macos-${architecture}-jdk"
  local java_home

  log "Creating macOS $architecture package from local JDK"
  prepare_common_directory "$destination"
  rm -rf "$extract_root"
  mkdir -p "$extract_root"
  tar -xzf "$jdk_archive" -C "$extract_root"
  java_home="$(find "$extract_root" -type f -path '*/Contents/Home/bin/java' -print -quit)"
  if [[ -z "$java_home" ]]; then
    echo "macOS x64 JDK archive has an unexpected layout." >&2
    exit 1
  fi
  java_home="$(cd "$(dirname "$java_home")/.." && pwd)"
  rm -rf "$destination/runtime"
  mkdir -p "$destination/runtime"
  cp -R "$java_home/." "$destination/runtime/"
  rm -rf "$extract_root"

  cp "$PROJECT_ROOT/packaging/templates/macos/start.sh" "$destination/start.sh"
  cp "$PROJECT_ROOT/packaging/templates/macos/stop.sh" "$destination/stop.sh"
  cp "$PROJECT_ROOT/packaging/templates/macos/start.command" "$destination/start.command"
  cp "$PROJECT_ROOT/packaging/templates/macos/stop.command" "$destination/stop.command"
  chmod +x "$destination/start.sh" "$destination/stop.sh" "$destination/start.command" "$destination/stop.command"

  rm -f "$archive"
  (cd "$RELEASE_ROOT" && COPYFILE_DISABLE=1 zip -qry "$archive" "$name")
  log "Created $archive"
}

build_macos_arm64() {
  build_macos "arm64" "$LOCAL_MACOS_ARM64_JDK"
}

build_macos_x64() {
  build_macos "x64" "$LOCAL_MACOS_X64_JDK"
}

require_command npm
require_command mvn
require_command zip
require_command unzip
require_command curl
mkdir -p "$RELEASE_ROOT"
prepare_application

case "$TARGET" in
  all)
    build_macos_arm64
    build_macos_x64
    build_windows_x64
    ;;
  macos-arm64)
    build_macos_arm64
    ;;
  windows-x64)
    build_windows_x64
    ;;
  macos-x64)
    build_macos_x64
    ;;
  *)
    echo "Usage: $0 [all|macos-arm64|macos-x64|windows-x64]" >&2
    exit 1
    ;;
esac

log "Portable package build completed"
