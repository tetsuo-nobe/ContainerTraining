# モジュール6 の完成形
# - exec 形式の CMD と、exec で起動する entrypoint スクリプト
# - アプリが SIGTERM を受け取って、グレースフルに終了する(app.py)
# - HEALTHCHECK でアプリの状態を確認する

FROM python:3.13.18-slim

WORKDIR /app

COPY app.py entrypoint.sh ./
RUN chmod +x entrypoint.sh

# ログを、すぐに標準出力に出す(バッファリングしない)
ENV PYTHONUNBUFFERED=1

EXPOSE 8081

# 5 秒ごとに /health を確認する。起動直後の 5 秒間は、失敗を数えない。2 回続けて失敗すると unhealthy になる
# Python 自身で確認するため、curl などの追加のツールはいらない
HEALTHCHECK --interval=5s --timeout=3s --start-period=5s --retries=2 \
  CMD ["python", "-c", "import urllib.request; urllib.request.urlopen('http://localhost:8081/health', timeout=2)"]

ENTRYPOINT ["/app/entrypoint.sh"]
CMD ["python", "app.py"]