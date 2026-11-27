#!/bin/sh
set -eu
cd -- "$(dirname -- "$0")"
CONFIG_PATH="${1:-config.yml}"
exec java -Djava.awt.headless=true -Xmx512m -jar kami-qqbot.jar "$CONFIG_PATH"
