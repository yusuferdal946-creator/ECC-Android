#!/data/data/com.termux/files/usr/bin/bash
# ECC Android/Termux installer.
# Installs the real ECC source (this repository) into Termux. It does NOT embed
# any API keys, and it does not touch shared storage unless you run
# `termux-setup-storage` yourself.
set -euo pipefail

if [ -z "${PREFIX:-}" ] || [ ! -d "$PREFIX" ] || ! echo "$PREFIX" | grep -q "com.termux"; then
  echo "[ECC-Android] Bu betik Termux icindir. Termux (F-Droid/GitHub surumu) icinde calistirin." >&2
  exit 1
fi

ARCH="$(uname -m)"
if [ "$ARCH" != "aarch64" ]; then
  echo "[ECC-Android] Uyari: hedef mimari aarch64 (arm64-v8a); algilanan: $ARCH" >&2
fi

ECC_HOME="${ECC_HOME:-$HOME/ecc}"
SRC_DIR="$(cd "$(dirname "$0")/../.." && pwd)"

echo "[ECC-Android] Paketler kuruluyor (nodejs-lts, git, python, tmux, termux-api)..."
pkg update -y
pkg install -y nodejs-lts git python tmux termux-api jq

NODE_MAJOR="$(node -p 'process.versions.node.split(".")[0]')"
if [ "$NODE_MAJOR" -lt 18 ]; then
  echo "[ECC-Android] Node >=18 gerekli, bulunan: $(node -v)" >&2
  exit 1
fi

if [ "$SRC_DIR" != "$ECC_HOME" ]; then
  echo "[ECC-Android] ECC kaynagi $ECC_HOME dizinine kopyalaniyor..."
  mkdir -p "$ECC_HOME"
  cp -a "$SRC_DIR"/. "$ECC_HOME"/
fi

cd "$ECC_HOME"
# Repo kendi installer'inda da kullanilan guvenli bayrak: lifecycle script'leri kapali.
npm install --ignore-scripts --no-audit --no-fund --omit=dev

# Termux'ta TMPDIR'in tanimli olmasi gerekir (os.tmpdir() bunu kullanir).
PROFILE="$HOME/.bashrc"
if ! grep -q "ECC_HOME=" "$PROFILE" 2>/dev/null; then
  {
    echo "export ECC_HOME=\"$ECC_HOME\""
    echo 'export TMPDIR="${TMPDIR:-$PREFIX/tmp}"'
    echo 'alias ecc="node $ECC_HOME/scripts/ecc.js"'
  } >> "$PROFILE"
fi

echo "[ECC-Android] Dogrulama: katalog sayilari"
node scripts/ci/catalog.js --text || true

cat <<MSG

[ECC-Android] Kurulum bitti.
Sonraki adimlar (elle, onayinizla):
  1) Bir AI araci kurun, ornegin:  npm install -g @anthropic-ai/claude-code
     (API anahtarini kendiniz girin; bu betik anahtar saklamaz)
  2) ECC'yi o araca kurun:         node $ECC_HOME/scripts/ecc.js --help
  3) Web paneli:                   node $ECC_HOME/scripts/dashboard-web.js 3456
APK uygulamasi icin: Termux'ta  ~/.termux/termux.properties  dosyasina
  allow-external-apps=true  ekleyin, sonra  termux-reload-settings  calistirin.
MSG
