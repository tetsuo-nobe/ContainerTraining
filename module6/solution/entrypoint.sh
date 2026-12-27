#!/bin/sh
# コンテナの起動時の初期化処理を行ってから、アプリを起動するスクリプト
set -e

echo "初期化: 設定を確認します (PORT=${PORT:-8081})"

# 渡されたコマンド(Dockerfile の CMD)を、このシェルを置き換えて実行する
# exec を付けると、アプリが PID 1 になり、docker stop の SIGTERM を直接受け取れる
exec "$@"