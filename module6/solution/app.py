"""コンテナのライフサイクルを学ぶための、小さな Web アプリ(標準ライブラリだけで動く)

エンドポイント:
  /                  アプリの情報(PID を含む)
  /health            ヘルスチェック用。/break を呼ぶと、500 を返すようになる
  /slow?seconds=N    N 秒かかるリクエスト(グレースフルシャットダウンの確認用)
  /alloc?mb=N        N MB のメモリを確保する(OOM の再現用)
  /break             /health を失敗させる(unhealthy の確認用)
  /crash             終了コード 1 で、プロセスを異常終了させる(再起動ポリシーの確認用)
"""
import os
import signal
import time
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

PORT = int(os.environ.get("PORT", "8081"))

# /alloc で確保したメモリを、プロセスが終了するまで保持する
allocated = []

# /break を呼ぶと True になり、/health が失敗するようになる
broken = False


def log(message):
    # ログは標準出力に出す。flush=True で、すぐに docker logs で読めるようにする
    print(time.strftime("%Y-%m-%d %H:%M:%S"), message, flush=True)


def int_param(query, name, default, maximum):
    """クエリパラメーターを整数として読む。不正な値は ValueError にする"""
    value = int(query.get(name, [str(default)])[0])
    if value < 0 or value > maximum:
        raise ValueError(name)
    return value


class Handler(BaseHTTPRequestHandler):
    def log_message(self, format, *args):
        log("リクエスト: " + (format % args))

    def respond(self, status, text):
        body = (text + "\n").encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        global broken
        url = urlparse(self.path)
        query = parse_qs(url.query)
        try:
            if url.path == "/":
                self.respond(200, "ライフサイクル確認用のアプリです (PID=%d)" % os.getpid())
            elif url.path == "/health":
                if broken:
                    self.respond(500, "unhealthy")
                else:
                    self.respond(200, "ok")
            elif url.path == "/slow":
                seconds = int_param(query, "seconds", 5, 120)
                log("%d 秒かかる処理を始めます" % seconds)
                time.sleep(seconds)
                log("%d 秒かかる処理が終わりました" % seconds)
                self.respond(200, "%d 秒かかる処理が終わりました" % seconds)
            elif url.path == "/alloc":
                mb = int_param(query, "mb", 100, 4096)
                log("%d MB のメモリを確保します" % mb)
                buf = bytearray(mb * 1024 * 1024)
                for i in range(0, len(buf), 4096):
                    buf[i] = 1  # すべてのページに書き込んで、実際にメモリを使わせる
                allocated.append(buf)
                total = sum(len(b) for b in allocated) // (1024 * 1024)
                self.respond(200, "%d MB を確保しました(合計 %d MB)" % (mb, total))
            elif url.path == "/break":
                broken = True
                log("/health が失敗するようになりました")
                self.respond(200, "/health が失敗するようになりました")
            elif url.path == "/crash":
                log("/crash が呼ばれました。終了コード 1 で終了します")
                os._exit(1)
            else:
                self.respond(404, "not found")
        except ValueError:
            self.respond(400, "パラメーターが正しくありません")


class Server(ThreadingHTTPServer):
    # 処理中のリクエストのスレッドを、終了するときに待つ
    daemon_threads = False

def main():
    server = Server(("0.0.0.0", PORT), Handler)

    def handle_signal(signum, frame):
        log("終了のシグナルを受け取りました。新しいリクエストの受け付けを止めて、処理中のリクエストが終わるのを待ちます")
        # serve_forever() を動かしているスレッドの中で shutdown() を呼ぶと止まらなくなるため、別のスレッドで呼ぶ
        threading.Thread(target=server.shutdown).start()

    signal.signal(signal.SIGTERM, handle_signal)  # docker stop が送るシグナル
    signal.signal(signal.SIGINT, handle_signal)   # Ctrl+C

    log("起動しました: ポート %d、PID %d" % (PORT, os.getpid()))
    server.serve_forever()
    server.server_close()  # 処理中のリクエストが終わるまで、ここで待つ
    log("終了します")


if __name__ == "__main__":
    main()