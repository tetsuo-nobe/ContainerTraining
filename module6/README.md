# ハンズオン 6: コンテナのライフサイクルとパターン

## 目的

コンテナは、起動して、動いて、止まります。この流れを、アプリと Dockerfile が正しく扱えないと、`docker stop` が遅れたり、処理の途中でリクエストが切れたり、メモリ不足で突然停止したりします。
このハンズオンでは、小さな Web アプリ(Python)を使って、次の問題をわざと起こし、アプリと Dockerfile を直します。

1. **`docker stop` が遅れる**: PID 1 と SIGTERM、`shell` 形式と `exec` 形式、entrypoint スクリプトの `exec`
2. **処理中のリクエストが切れる**: グレースフルシャットダウン
3. **アプリの状態が分からない、落ちても戻らない**: `HEALTHCHECK`、終了コード、再起動ポリシー
4. **メモリ不足で強制終了される**: メモリ制限と OOM

## 所要時間

約 40 分

## 前提

- Docker が使えること(トレーニングの開発環境の code-server、Docker Desktop、または Docker Engine)
- `curl` が使えること(Windows の PowerShell では `curl.exe` と入力します)
- このハンズオンのアプリは、これまでの ToDo アプリとは別のアプリです。画面はなく、`curl` で呼び出します

## フォルダ構成

```
module6/
├── README.md        このファイル
├── app/             ハンズオンで使うアプリ(問題を含む状態)
│   ├── app.py
│   ├── Dockerfile
│   └── entrypoint.sh
└── solution/        完成形(答え合わせ用)
    ├── app.py
    ├── Dockerfile
    └── entrypoint.sh
```

## アプリの概要

標準ライブラリだけで動く、Python の小さな Web アプリです。ポートは 8081 番です。

| パス | 内容 |
|---|---|
| `/` | アプリの情報を返す。プロセスの ID(PID)を含む |
| `/health` | ヘルスチェック用。`/break` を呼んだあとは、500 を返す |
| `/slow?seconds=N` | N 秒かかるリクエスト(グレースフルシャットダウンの確認用) |
| `/alloc?mb=N` | N MB のメモリを確保する(OOM の再現用) |
| `/break` | `/health` を失敗させる(unhealthy の確認用) |
| `/crash` | 終了コード 1 で、プロセスを異常終了させる(再起動ポリシーの確認用) |

ログは、標準出力に出します。

## このハンズオンで作るイメージ

| タグ | 内容 | 手順 |
|---|---|---|
| `lifecycle-app:v1` | シェル形式の `CMD`(出発点) | 手順 1 |
| `lifecycle-app:v2` | `exec` 形式の `CMD` | 手順 2-2 |
| `lifecycle-app:v3` | アプリが SIGTERM を処理する | 手順 2-3 |
| `lifecycle-app:v4` | entrypoint スクリプトを使う(`exec` なし) | 手順 2-5 |
| `lifecycle-app:v5` | entrypoint スクリプトで `exec` を使う | 手順 2-5 |
| `lifecycle-app:v6` | `HEALTHCHECK` を追加する | 手順 3-1 |

## 計測記録シート

Excel ファイル(`handson-record-sheet.xlsx`)の「モジュール6」シートに記録します。次の表は、そのシートと同じ項目です。

**`docker stop` の結果**

| 計測項目 | v1 (shell 形式) | v2 (exec 形式) | v3 (SIGTERM 処理) | v4 (entrypoint、exec なし) | v5 (entrypoint、exec あり) |
|---|---|---|---|---|---|
| `docker stop` にかかった秒数 | | | | | |
| 終了コード | | | | | |

**再起動の結果**

| 計測項目 | 値 |
|---|---|
| `/crash` のあとの `RestartCount` | |

**OOM の結果**

| 計測項目 | `-m 64m` で `/alloc?mb=200` | `-m 256m` で `/alloc?mb=100` |
|---|---|---|
| `OOMKilled` の値 | | |
| 終了コード | | |

秒数は、Linux / macOS では `time` の `real`、Windows では `Measure-Command` の `TotalSeconds` を記録します。

---

## 手順 1: 準備

`cd module6/app` のように、フォルダを移動するコマンドは、**リポジトリのルート(`ContainerTraining` フォルダ)を基準**にしています。まず、今いるフォルダを確認します。

```bash
pwd
```

表示されたパスが `ContainerTraining` で終わっていれば、リポジトリのルートにいます。モジュール 5 の続きで、`.../ContainerTraining/module5/app` にいる場合は、リポジトリのルートまで戻ります。

```bash
cd ../..
```

リポジトリのルートから、`module6/app` ディレクトリに移動します。以降のコマンドは、特に断りがなければ `app/` で実行します。

```bash
cd module6/app
```

使うベースイメージを、先にダウンロードしておきます。

```bash
docker pull python:3.13.18-slim
```

### 1-1. 出発点のイメージを作って、動かす

`app/` の `Dockerfile` を確認します。次の点が、このあと問題になります。

```dockerfile
CMD python app.py; echo "app.py が終了しました"
```

`CMD` の書き方が、**シェル形式**(`[...]` で囲まない書き方)です。

ビルドして、起動します。

```bash
docker build -t lifecycle-app:v1 .
docker run -d --name lifecycle -p 8081:8081 lifecycle-app:v1
```

数秒待ってから、ログと、アプリの応答を確認します。

```bash
docker logs lifecycle
```

```bash
curl http://localhost:8081/
```

`起動しました: ポート 8081、PID ...` というログと、`ライフサイクル確認用のアプリです (PID=...)` という応答が表示されます。PID の値を、メモします(このあと、変わります)。

> [!NOTE]
> アプリは、ログを標準出力に出しています(`docker logs` で読めます)。Python は、標準出力がファイルや `docker logs` につながっている場合、出力をためてから書き出す(バッファリング)ことがあり、ログがすぐに表示されません。このため、Dockerfile で `ENV PYTHONUNBUFFERED=1` を設定し、アプリでも `print(..., flush=True)` を使っています。

## 手順 2: `docker stop` が遅れる問題を直す

### 2-1. シェル形式の `CMD` では、`docker stop` が遅れる

起動中のコンテナで、プロセスを確認します。`docker top` は、コンテナの中で動いているプロセスの一覧を表示します。

```bash
docker top lifecycle
```

次のように、2 つのプロセスが表示されます(数値は、環境によって異なります)。

```
UID    PID     PPID    C    STIME   TTY   TIME       CMD
root   12345   12320   0    10:00   ?     00:00:00   /bin/sh -c python app.py; echo "app.py が終了しました"
root   12370   12345   0    10:00   ?     00:00:00   python app.py
```

シェル形式の `CMD` は、`/bin/sh -c "..."` として実行されます。このため、コンテナの最初のプロセス(PID 1)は、**シェル**で、アプリ(`python app.py`)は、その子プロセスです。`PPID`(親のプロセスの ID)の列で、親子の関係を確認できます。

では、コンテナを止めます。`docker stop` が、どのくらいかかるかを測ります。

```bash
# Linux / macOS
time docker stop lifecycle
```

```powershell
# Windows (PowerShell)
Measure-Command { docker stop lifecycle | Out-Default } | Select-Object TotalSeconds
```

**期待される結果は、約 10 秒かかることです。** 秒数を、計測記録シートの「v1」の列に記録します。

終了コードと、ログを確認します。

```bash
docker inspect --format '{{.State.ExitCode}}' lifecycle
```

```bash
docker logs lifecycle
```

終了コードは `137` です。ログには、終了の処理の記録がありません。アプリは、終了のシグナルを受け取らないまま、強制的に止められました。終了コードを、計測記録シートに記録します。

コンテナを削除します。

```bash
docker rm lifecycle
```

> [!NOTE]
> **`docker stop` の仕組み**: `docker stop` は、まず、コンテナの PID 1 に **SIGTERM** というシグナル(「終了してください」という通知)を送ります。10 秒(既定)待っても、止まらなければ、**SIGKILL**(強制終了)を送ります。終了コードの `137` は、`128 + 9`(SIGKILL の番号)で、強制終了されたことを示します。
> シェル形式では、SIGTERM は PID 1 のシェルに届きます。シェルは、このシグナルを子プロセス(アプリ)に転送しません。このため、アプリは SIGTERM を受け取れず、10 秒後に強制終了されます。

> [!NOTE]
> `CMD python app.py` のように、コマンドが 1 つだけの場合は、シェルの種類によって、シェルが、そのコマンドを直接実行して、自分と置き換えることがあります(その場合は、`exec` 形式と同じ動きになります)。この手順では、`; echo "..."` を付けて、必ずシェルが残るようにしています。

### 2-2. `exec` 形式にしても、まだ遅い

`Dockerfile` の `CMD` を、**`exec` 形式**(`["...", "..."]` で囲む書き方)に**上書き**します。`exec` 形式では、シェルを経由せず、アプリが直接、PID 1 として実行されます。

```dockerfile
# 変更前
CMD python app.py; echo "app.py が終了しました"

# 変更後
CMD ["python", "app.py"]
```

ビルドして、起動します。

```bash
docker build -t lifecycle-app:v2 .
docker run -d --name lifecycle -p 8081:8081 lifecycle-app:v2
```

数秒待ってから、確認します。

```bash
curl http://localhost:8081/
docker top lifecycle
```

応答の `PID=` が **`1`** になり、`docker top` には、`python app.py` の 1 つだけが表示されます。アプリが PID 1 になりました。

止めて、時間を測ります。

```bash
# Linux / macOS
time docker stop lifecycle
```

```powershell
# Windows (PowerShell)
Measure-Command { docker stop lifecycle | Out-Default } | Select-Object TotalSeconds
```

```bash
docker inspect --format '{{.State.ExitCode}}' lifecycle
docker rm lifecycle
```

**期待される結果は、今回も約 10 秒かかり、終了コードが `137` になることです。** 秒数と終了コードを、計測記録シートの「v2」の列に記録します。

`exec` 形式にして、SIGTERM がアプリに届くようになったのに、止まりません。理由は、アプリが SIGTERM を**処理するコードを持っていない**からです。

> [!IMPORTANT]
> Linux では、PID 1 のプロセスは、特別に扱われます。PID 1 は、シグナルを処理するコード(ハンドラー)を、自分で登録していない場合、SIGTERM のような通常のシグナルを、**無視**されます。Python は、SIGTERM のハンドラーを自動では登録しません。そのため、PID 1 の Python アプリは、`docker stop` の SIGTERM を無視し、10 秒後に SIGKILL で強制終了されます。
> アプリが PID 1 になる場合は、アプリ自身が、SIGTERM を処理する必要があります。

### 2-3. アプリで SIGTERM を処理する

`app.py` を、SIGTERM を受け取ったら、終了の処理をして、終わるように書き換えます。次の (1)(2) を順に行います。

**(1) `import signal` を追記する**

ファイルの先頭の近くにある `import os` の次の行に、`import signal` を**追記**します。

```python
# 変更前
import os
import time
import threading

# 変更後
import os
import signal
import time
import threading
```

**(2) `main()` 関数を書き換える**

ファイルの末尾にある `def main():` から `main()` の呼び出しまでの部分(`if __name__ == "__main__":` の行を含む、末尾の 2 つの定義)を、次の内容で**上書き**します。

```python
# 変更前
def main():
    server = Server(("0.0.0.0", PORT), Handler)
    log("起動しました: ポート %d、PID %d" % (PORT, os.getpid()))
    server.serve_forever()
    server.server_close()
    log("終了します")


if __name__ == "__main__":
    main()
```

```python
# 変更後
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
```

| 追加した処理 | 役割 |
|---|---|
| `signal.signal(signal.SIGTERM, handle_signal)` | SIGTERM を受け取ったときに、`handle_signal` を呼ぶように登録する |
| `server.shutdown()` | 新しいリクエストの受け付けを止め、`serve_forever()` を終わらせる |
| `server.server_close()` | 処理中のリクエストが、すべて終わるまで待つ(`Server` クラスで `daemon_threads = False` にしてある) |

完成形は `solution/app.py` です。

ビルドして、起動します。

```bash
docker build -t lifecycle-app:v3 .
docker run -d --name lifecycle -p 8081:8081 lifecycle-app:v3
```

数秒待ってから、止めて、時間を測ります。

```bash
# Linux / macOS
time docker stop lifecycle
```

```powershell
# Windows (PowerShell)
Measure-Command { docker stop lifecycle | Out-Default } | Select-Object TotalSeconds
```

```bash
docker inspect --format '{{.State.ExitCode}}' lifecycle
docker logs lifecycle
```

**期待される結果は、1 秒前後で止まり、終了コードが `0` になることです。** ログに、`終了のシグナルを受け取りました...` と `終了します` が出ています。秒数と終了コードを、計測記録シートの「v3」の列に記録します。

```bash
docker rm lifecycle
```

> [!NOTE]
> 終了コードは、プロセスの終わり方を表す数値です。`0` は、正常終了です。`1` などの 0 以外は、異常終了です。`128 + シグナルの番号` は、シグナルで止められたことを示します(`137` = 128 + 9 = SIGKILL、`143` = 128 + 15 = SIGTERM で止められた場合)。このアプリは、SIGTERM を自分で処理して、正常に終わったため、`0` になります。

### 2-4. グレースフルシャットダウンを確認する

グレースフルシャットダウンは、新しいリクエストの受け付けを止め、処理中のリクエストが終わるのを待ってから、終了することです。2-3 のアプリは、これを行えます。確認します。

コンテナを起動します。

```bash
docker run -d --name lifecycle -p 8081:8081 lifecycle-app:v3
```

数秒待ってから、**このターミナルで**、30 秒かかるリクエストを送ります。

```bash
curl "http://localhost:8081/slow?seconds=30"
```

この `curl` が終わるのを待たずに、**もう 1 つ別のターミナル**を開いて(code-server では、メニューの「Terminal」から「New Terminal」を選びます)、コンテナを止めます。リクエストの処理は 30 秒かかるため、ターミナルを開く時間は、十分にあります。

`docker stop` には、`-t 40` を付けます。`-t` は、SIGTERM を送ってから、強制終了(SIGKILL)するまでに待つ秒数です。既定は 10 秒ですが、30 秒かかる処理が終わるのを待つため、40 秒に延ばします。

```bash
docker stop -t 40 lifecycle
```

**期待される結果は、`curl` が、途中で切れずに、`30 秒かかる処理が終わりました` という応答を受け取り、そのあとで、`docker stop` が終わることです。** `docker stop` は、処理中のリクエストが終わる(`curl` を実行してから約 30 秒後)まで待ってから、コンテナを止めます。待っている間、`docker stop` のコマンドは、終わりません。

ログで、順番を確認します。

```bash
docker logs lifecycle
```

`30 秒かかる処理を始めます`、`終了のシグナルを受け取りました...`、`30 秒かかる処理が終わりました`、`終了します` の順に、出力されています。

```bash
docker rm lifecycle
```

> [!WARNING]
> `docker stop` が待つのは、既定で 10 秒です。`-t` を付けずに、30 秒かかる処理の最中に `docker stop` を実行すると、10 秒後に SIGKILL で強制終了され、リクエストは切れます(`curl` は、応答を受け取れず、エラーになります)。処理の長さに合わせて、`docker stop -t` で、待つ時間を延ばします。待つ時間の決め方は、スライドで説明します。
### 2-5. entrypoint スクリプトでは、`exec` が必要

コンテナの起動時に、初期化の処理(設定の確認など)をしてから、アプリを起動したいことがあります。そのような処理は、**entrypoint スクリプト**に書きます。`app/entrypoint.sh` を開いて、内容を確認します。

```sh
#!/bin/sh
set -e

echo "初期化: 設定を確認します (PORT=${PORT:-8081})"

# 渡されたコマンド(Dockerfile の CMD)を実行する
"$@"
```

最後の `"$@"` は、`CMD` で渡されたコマンド(`python app.py`)を実行します。

この entrypoint スクリプトを使うように、`Dockerfile` を書き換えます。次の (1)(2)(3) を順に行います。

**(1) `COPY` を上書きし、`RUN chmod` を追記する**

```dockerfile
# 変更前
COPY app.py .

# 変更後
COPY app.py entrypoint.sh ./
RUN chmod +x entrypoint.sh
```

**(2) `ENTRYPOINT` を追記する**

ファイルの末尾の `CMD ["python", "app.py"]` の**直前**に、次の 1 行を**追記**します。

```dockerfile
# 追記する内容
ENTRYPOINT ["/app/entrypoint.sh"]
```

書き換えた後の `Dockerfile` は、次のようになります。

```dockerfile
FROM python:3.13.18-slim

WORKDIR /app

COPY app.py entrypoint.sh ./
RUN chmod +x entrypoint.sh

# ログを、すぐに標準出力に出す(バッファリングしない)
ENV PYTHONUNBUFFERED=1

EXPOSE 8081

ENTRYPOINT ["/app/entrypoint.sh"]
CMD ["python", "app.py"]
```

| 命令 | 役割 |
|---|---|
| `ENTRYPOINT` | コンテナの起動時に、必ず実行するコマンド。`CMD` の内容は、`ENTRYPOINT` の引数として渡される |
| `CMD` | `ENTRYPOINT` に渡す、既定の引数。ここでは、`python app.py` |

ビルドして、起動します。

```bash
docker build -t lifecycle-app:v4 .
docker run -d --name lifecycle -p 8081:8081 lifecycle-app:v4
```

数秒待ってから、確認します。

```bash
docker logs lifecycle
curl http://localhost:8081/
docker top lifecycle
```

ログの最初に、`初期化: 設定を確認します (PORT=8081)` が出ています。しかし、応答の `PID=` は、`1` ではありません。`docker top` には、`/bin/sh /app/entrypoint.sh python app.py` と、その子の `python app.py` が表示されます。スクリプトのシェルが PID 1 で、アプリはその子プロセスになっています。

止めて、時間を測ります。

```bash
# Linux / macOS
time docker stop lifecycle
```

```powershell
# Windows (PowerShell)
Measure-Command { docker stop lifecycle | Out-Default } | Select-Object TotalSeconds
```

```bash
docker inspect --format '{{.State.ExitCode}}' lifecycle
docker rm lifecycle
```

**期待される結果は、約 10 秒かかり、終了コードが `137` になることです。** アプリは、SIGTERM を処理するコードを持っていますが、SIGTERM は、PID 1 のシェルに届き、アプリには転送されないためです。秒数と終了コードを、計測記録シートの「v4」の列に記録します。

`entrypoint.sh` の最後の行を、**`exec` を付けた書き方に上書き**します。`exec` は、シェルが、渡されたコマンドに**置き換わる**ようにします。

```sh
# 変更前
"$@"

# 変更後
exec "$@"
```

ビルドして、起動します。

```bash
docker build -t lifecycle-app:v5 .
docker run -d --name lifecycle -p 8081:8081 lifecycle-app:v5
```

数秒待ってから、確認します。

```bash
curl http://localhost:8081/
```

応答の `PID=` が `1` になっています。止めて、時間を測ります。

```bash
# Linux / macOS
time docker stop lifecycle
```

```powershell
# Windows (PowerShell)
Measure-Command { docker stop lifecycle | Out-Default } | Select-Object TotalSeconds
```

```bash
docker inspect --format '{{.State.ExitCode}}' lifecycle
docker rm lifecycle
```

**期待される結果は、1 秒前後で止まり、終了コードが `0` になることです。** 秒数と終了コードを、計測記録シートの「v5」の列に記録します。

> [!IMPORTANT]
> entrypoint スクリプトの最後は、`exec "$@"` と書きます。`exec` を付けないと、スクリプトのシェルが PID 1 のまま残り、アプリに SIGTERM が届かなくなります。初期化の処理を行う entrypoint スクリプトでは、よく起きる間違いです。

## 手順 3: ヘルスチェックと再起動

### 3-1. `HEALTHCHECK` を追加する

`docker ps` で、コンテナが `Up`(起動中)と表示されていても、アプリが正常に応答しているとは限りません。`HEALTHCHECK` を設定すると、Docker が、定期的にアプリの状態を確認し、結果を表示します。

`Dockerfile` の、`EXPOSE 8081` の行と、`ENTRYPOINT` の行の間に、次の `HEALTHCHECK` を**追記**します。既存の行は変えません。

```dockerfile
# 追記する内容
# 5 秒ごとに /health を確認する。起動直後の 5 秒間は、失敗を数えない。2 回続けて失敗すると unhealthy になる
# Python 自身で確認するため、curl などの追加のツールはいらない
HEALTHCHECK --interval=5s --timeout=3s --start-period=5s --retries=2 \
  CMD ["python", "-c", "import urllib.request; urllib.request.urlopen('http://localhost:8081/health', timeout=2)"]
```

| オプション | 意味 |
|---|---|
| `--interval=5s` | 5 秒ごとに確認する |
| `--timeout=3s` | 1 回の確認に、3 秒以上かかったら失敗とする |
| `--start-period=5s` | 起動直後の 5 秒間は、失敗しても数えない(アプリの起動を待つ) |
| `--retries=2` | 2 回続けて失敗したら、`unhealthy` とする |

確認のコマンドは、正常(終了コード 0)のときは成功、エラー(0 以外)のときは失敗とみなされます。`/health` が 500 を返すと、`urlopen` が例外を出して、終了コード 1 になります。

完成形は `solution/Dockerfile` です。

ビルドして、起動します。

```bash
docker build -t lifecycle-app:v6 .
docker run -d --name lifecycle -p 8081:8081 lifecycle-app:v6
```

起動の直後に、状態を確認します。

```bash
docker ps
```

`STATUS` の列に、`Up ... (health: starting)` と表示されます。10 秒ほど待って、もう一度確認します。

```bash
docker ps
```

`STATUS` が `Up ... (healthy)` に変わります。

```bash
docker inspect --format '{{.State.Health.Status}}' lifecycle
```

`healthy` と表示されます。

### 3-2. アプリが unhealthy になると

`/break` を呼んで、`/health` が失敗するようにします。

```bash
curl http://localhost:8081/break
```

15 秒ほど待ってから、状態を確認します(5 秒おきに確認し、2 回続けて失敗するためです)。

```bash
docker ps
```

`STATUS` が `Up ... (unhealthy)` に変わります。

> [!WARNING]
> Docker は、`unhealthy` になっても、コンテナを**自動では再起動しません**。状態を表示するだけです。`unhealthy` のコンテナを再起動する仕組みは、Docker の外側(Docker Compose、Kubernetes などのオーケストレーター)が担います。

コンテナを削除します。

```bash
docker rm -f lifecycle
```

### 3-3. 異常終了したときの再起動ポリシー

アプリが異常終了(終了コードが 0 以外)したとき、Docker に、自動で再起動させることができます。`--restart` で、**再起動ポリシー**を指定します。

```bash
docker run -d --name lifecycle-restart --restart on-failure:3 -p 8081:8081 lifecycle-app:v6
```

`on-failure:3` は、「異常終了したときだけ、最大 3 回まで、再起動する」という意味です。

数秒待ってから、`/crash` を呼んで、アプリを異常終了させます。

```bash
curl http://localhost:8081/crash
```

`curl` は、応答を受け取れず、エラーになります(`Empty reply from server` など)。アプリは、終了コード 1 で終了しました。数秒待ってから、状態を確認します。

```bash
docker ps
```

`STATUS` が `Up 数秒` になっています。コンテナが、自動で再起動されました。再起動の回数と、ログを確認します。

```bash
docker inspect --format '{{.RestartCount}}' lifecycle-restart
```

```bash
docker logs lifecycle-restart
```

`RestartCount` は `1` です。ログには、`/crash が呼ばれました...` のあとに、`初期化: ...` と `起動しました: ...` が、もう一度出ています。`RestartCount` を、計測記録シートに記録します。

次に、`docker stop` で、人が止めます。

```bash
docker stop lifecycle-restart
docker inspect --format '{{.State.ExitCode}} {{.RestartCount}}' lifecycle-restart
docker ps -a
```

終了コードは `0` で、再起動されません。`on-failure` は、終了コードが 0 以外のときだけ、再起動するためです。

```bash
docker rm lifecycle-restart
```

> [!NOTE]
> 再起動ポリシーには、ほかに、`always`(止まったら、常に再起動する)や、`unless-stopped`(人が止めた場合以外は、再起動する)があります。使い分けは、スライドで説明します。再起動しても、アプリの中のデータ(メモリ上のもの)は、消えます。

## 手順 4: メモリ不足(OOM)

コンテナには、使えるメモリの上限を、`-m` で指定できます。アプリがその上限を超えてメモリを使うと、Linux が、プロセスを強制終了します。これを **OOM**(Out Of Memory)による強制終了と呼びます。

### 4-1. OOM を起こす

メモリの上限を 64 MB にして、起動します。

```bash
docker run -d --name lifecycle-oom -m 64m -p 8081:8081 lifecycle-app:v6
```

数秒待ってから、200 MB のメモリを確保させます。

```bash
curl "http://localhost:8081/alloc?mb=200"
```

`curl` は、応答を受け取れず、エラーになります(`Empty reply from server` など)。確認します。

```bash
docker inspect --format '{{.State.OOMKilled}} {{.State.ExitCode}}' lifecycle-oom
```

```bash
docker logs lifecycle-oom
```

**期待される結果は、`true 137` と表示されることです。** `OOMKilled` が `true` で、終了コードが `137`(SIGKILL による強制終了)です。ログには、`200 MB のメモリを確保します` の記録があり、そのあとの `終了します` はありません。アプリが、終了の処理をする機会がないまま、強制終了されたためです。結果を、計測記録シートに記録します。

```bash
docker rm lifecycle-oom
```

### 4-2. メモリの上限を見直して、直す

アプリが必要とするメモリに対して、上限が小さすぎました。上限を 256 MB に上げて、100 MB の確保を試します。

```bash
docker run -d --name lifecycle-oom -m 256m -p 8081:8081 lifecycle-app:v6
```

数秒待ってから、確保させます。

```bash
curl "http://localhost:8081/alloc?mb=100"
```

`100 MB を確保しました` という応答が返ります。メモリの使用量を確認します。

```bash
docker stats --no-stream lifecycle-oom
```

`MEM USAGE / LIMIT` の列に、上限(256MiB)に対する、使用量(100MiB 前後)が表示されます。確認の結果を、計測記録シートに記録します。

```bash
docker inspect --format '{{.State.OOMKilled}} {{.State.ExitCode}}' lifecycle-oom
```

`false 0` と表示されます(コンテナは、動いたままです)。

```bash
docker rm -f lifecycle-oom
```

> [!NOTE]
> メモリの上限は、アプリが実際に使う量を測って決めます。小さすぎると OOM で止まり、大きすぎると、ほかのコンテナのためのメモリを圧迫します。メモリの使用量が増え続けるアプリ(メモリリーク)は、上限を上げるだけでは直りません。アプリの修正が必要です。
> JVM(Java)のアプリは、コンテナの上限に合わせて、ヒープの大きさを自動で決めるため、メモリ不足が、OOM による強制終了ではなく、Java のエラーになることがあります。この違いは、スライドで説明します。

## 手順 5: 後片付け

コンテナが残っていないことを確認します。

```bash
docker ps -a
```

このハンズオンで作ったイメージを削除します。

```bash
docker image rm lifecycle-app:v1 lifecycle-app:v2 lifecycle-app:v3 lifecycle-app:v4 lifecycle-app:v5 lifecycle-app:v6
```

## まとめ

| 学んだこと | 内容 |
|---|---|
| `docker stop` の仕組み | PID 1 に SIGTERM を送り、10 秒待っても止まらなければ、SIGKILL で強制終了する |
| `shell` 形式と `exec` 形式 | シェル形式では、シェルが PID 1 になり、SIGTERM をアプリに転送しない。`exec` 形式では、アプリが PID 1 になる |
| PID 1 とシグナル | PID 1 のプロセスは、シグナルのハンドラーを登録していないと、SIGTERM を無視される。アプリが SIGTERM を処理する必要がある |
| グレースフルシャットダウン | SIGTERM を受け取ったら、新しいリクエストを止め、処理中のリクエストが終わるのを待ってから、終了する |
| entrypoint スクリプト | 初期化の処理を行える。最後は `exec "$@"` と書いて、アプリを PID 1 にする |
| 終了コード | `0` は正常、`1` などは異常、`137` は SIGKILL による強制終了 |
| `HEALTHCHECK` | アプリの状態を `healthy` か `unhealthy` で表示する。自動の再起動はしない |
| 再起動ポリシー | `--restart on-failure` などで、異常終了したときに、自動で再起動させる |
| OOM | メモリの上限(`-m`)を超えると、強制終了される。`docker inspect` の `OOMKilled` で確認する |
| ログ | 標準出力に出す。Python では、バッファリングをしない設定が必要 |

## トラブルシューティング

| 症状 | 対処 |
|---|---|
| 手順 2-1 の `docker stop` が、すぐに終わる | シェルが、`python app.py` を直接実行して、`exec` 形式と同じ動きになっています。`docker top` で、PID 1 が `python app.py` になっていないか確認します。`Dockerfile` の `CMD` の行が、`CMD python app.py; echo "app.py が終了しました"` になっているか確認します |
| `docker logs` に、何も表示されない | アプリの起動に数秒かかります。少し待ってから、もう一度実行します。`ENV PYTHONUNBUFFERED=1` の行が、`Dockerfile` にあるか確認します |
| 手順 2-3 の `docker stop` が、約 10 秒かかる | `app.py` の書き換えが、すべて反映されているか確認します(`import signal` と `main()` の両方)。書き換えたあとで、`docker build` をやり直したかも確認します |
| 手順 2-5 の `docker run` で、`exec ... permission denied` のようなエラーになる | `Dockerfile` に `RUN chmod +x entrypoint.sh` があるか確認します |
| 手順 2-5 の `docker run` で、`exec ... no such file or directory` のようなエラーになる | `entrypoint.sh` の改行コードが、Windows 形式(CRLF)になっている可能性があります。Linux 形式(LF)に直すか、`solution/entrypoint.sh` をコピーします |
| 手順 3-1 で、`unhealthy` のまま `healthy` にならない | `docker logs lifecycle` で、アプリが起動しているか確認します。`HEALTHCHECK` のコマンドの綴りを確認します |
| 手順 4-1 で、`OOMKilled` が `false` になる | メモリの上限(`-m 64m`)を付け忘れていないか確認します。ホストでメモリのスワップが有効だと、上限を超えても、すぐには強制終了されないことがあります。`/alloc?mb=` の値を大きくして、試します |
| `Conflict. The container name "/lifecycle" is already in use` | 前のコンテナが残っています。`docker rm -f lifecycle` で削除します |
| `port is already allocated` | 前のコンテナが残っています。`docker ps -a` で確認し、`docker rm -f` で削除します |
