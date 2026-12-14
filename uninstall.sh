#!/usr/bin/env bash
set -euo pipefail

APP_NAME="submatrix"
rm -rf "$HOME/.local/share/$APP_NAME"
rm -f "$HOME/.local/bin/$APP_NAME"
echo "$APP_NAME uninstalled."
