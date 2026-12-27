# モジュール6 の出発点: 問題を含む Dockerfile
# シェル形式の CMD を使っている

FROM python:3.13.18-slim

WORKDIR /app

COPY app.py .

# ログを、すぐに標準出力に出す(バッファリングしない)
ENV PYTHONUNBUFFERED=1

EXPOSE 8081

# シェル形式の CMD。コンテナの中では、/bin/sh -c "..." として実行される
CMD python app.py; echo "app.py が終了しました"