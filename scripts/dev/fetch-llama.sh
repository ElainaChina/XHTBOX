#!/usr/bin/env bash
# 拉取固定版本的 llama.cpp（不入库），供 Android NDK 构建 libsora_llama.so。
set -euo pipefail

LLAMA_COMMIT="171527522610996f5f0acf12334e185156ca8f44" # v1.1.1
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DEST="$REPO_ROOT/third_party/llama.cpp"

if [[ -f "$DEST/include/llama.h" ]] && \
   [[ "$(git -C "$DEST" rev-parse HEAD 2>/dev/null || true)" == "$LLAMA_COMMIT" ]]; then
  echo "llama.cpp 已是 $LLAMA_COMMIT"
  exit 0
fi

echo "==> 拉取 llama.cpp $LLAMA_COMMIT"
rm -rf "$DEST"
mkdir -p "$(dirname "$DEST")"
git init -q "$DEST"
git -C "$DEST" remote add origin https://github.com/ggml-org/llama.cpp
git -C "$DEST" fetch --depth 1 origin "$LLAMA_COMMIT"
git -C "$DEST" checkout -q FETCH_HEAD
test -f "$DEST/include/llama.h"
echo "llama.cpp 就绪：$DEST"
