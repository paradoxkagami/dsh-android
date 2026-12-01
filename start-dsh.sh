#!/data/data/com.termux/files/usr/bin/bash
set -e
cd "$HOME/dsh-app"
export LD_LIBRARY_PATH="${PREFIX:-/data/data/com.termux/files/usr}/lib"
exec node --expose-internals node_modules/@deepseek-ai/dsh/lib/bin.js web --no-open "$@"
