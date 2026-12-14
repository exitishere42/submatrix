#!/usr/bin/env bash
set -euo pipefail

APP_NAME="submatrix"
REPO="exitishere42/submatrix"
INSTALL_DIR="$HOME/.local/share/$APP_NAME"
BIN_DIR="$HOME/.local/bin"

mkdir -p "$INSTALL_DIR" "$BIN_DIR"

echo "Installing $APP_NAME..."
JAR_URL=$(curl -fsSL "https://api.github.com/repos/$REPO/releases/latest" | grep -oE '"browser_download_url":\s*"[^"]+-all\.jar"' | head -n1 | cut -d'"' -f4)
if [ -z "$JAR_URL" ]; then
  echo "Error: Could not find release JAR."
  exit 1
fi

curl -fsSL "$JAR_URL" -o "$INSTALL_DIR/submatrix.jar"

cat > "$BIN_DIR/$APP_NAME" <<EOF
#!/usr/bin/env bash
exec java -jar "$INSTALL_DIR/submatrix.jar" "\$@"
EOF
chmod +x "$BIN_DIR/$APP_NAME"

echo "$APP_NAME installed! Run '$APP_NAME' to launch."
