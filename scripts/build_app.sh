#!/bin/bash
set -euo pipefail

VERSION="${VERSION:-0.1.0}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
BUILD="$ROOT/build/app"
APP="$ROOT/build/MihomoBox"
mkdir -p "$BUILD/seed"

if [ ! -x "$ROOT/bin/mihomo" ]; then
  echo "缺少 bin/mihomo，请先放入编译好的 mihomo 内核" >&2
  exit 1
fi

cp "$ROOT/config.example.yaml" "$BUILD/seed/config.yaml"
python3 -m PyInstaller --noconfirm --clean --onefile --name mihomobox-server \
  --add-data "$ROOT/web:web" \
  --add-data "$BUILD/seed:seed" \
  --distpath "$BUILD/dist" \
  --workpath "$BUILD/work" \
  --specpath "$BUILD" \
  "$ROOT/server.py"

rm -rf "$APP"
mkdir -p "$APP/bin"
cp "$BUILD/dist/mihomobox-server" "$APP/bin/"
cp "$ROOT/bin/mihomo" "$APP/bin/mihomo"
cp "$ROOT/packaging/mihomobox" "$APP/mihomobox"
chmod +x "$APP/mihomobox" "$APP/bin/mihomobox-server" "$APP/bin/mihomo"

cd "$ROOT"
tar -czf "mihomo-box-${VERSION}-linux-x64.tar.gz" -C "$ROOT/build" MihomoBox || true
echo "应用目录已生成：$APP"
