# ハンズオン 2: Webアプリケーションのコンテナイメージのビルド

## 目的

モジュール 1 で準備した ToDo アプリの Dockerfile を書き、`docker build` でイメージを作成して `docker run` で動かします。
ポートの公開と環境変数の渡し方を確認したあと、この「素朴な Dockerfile」のイメージサイズとビルド時間を計測します。計測値は、モジュール 3 以降で改善の効果を比べる基準になります。

## 所要時間

約 60 分

## 前提

- Docker が使えること(Docker Desktop または Docker Engine)。`docker version` で Client と Server の両方が表示されることを確認します
- インターネットに接続できること(ベースイメージと Maven の依存ライブラリをダウンロードします)
- `curl` が使えること(Windows の PowerShell では `curl.exe` と入力します)
- このハンズオンではホストの JDK と Maven は使いません。ビルドはすべてコンテナの中で行います

## ブラウザーでアプリを開く方法

トレーニングの開発環境(EC2 上の code-server)では、コマンドは code-server のターミナルで実行します。`curl http://localhost:8081/...` のように、ターミナルからはそのまま `localhost` で接続できます。

ブラウザーからアプリを開くときは、`localhost` ではなく、code-server のポートプロキシを使います。code-server を開いている URL のパスを `/proxy/<ホスト側のポート>/` に置き換えます。

| 手順書の表記 | ブラウザーで開く URL |
|---|---|
| `http://localhost:8081/` | `https://<code-server のドメイン>/proxy/8081/` |
| `http://localhost:9090/` | `https://<code-server のドメイン>/proxy/9090/` |

例えば code-server を `https://d1234abcd.cloudfront.net/?folder=/home/ec2-user/environment` で開いている場合、ホストの 8081 番は `https://d1234abcd.cloudfront.net/proxy/8081/` で開けます。

> [!IMPORTANT]
> - URL の最後の `/` を省略しないでください。省略すると、画面は表示されても ToDo の一覧や追加が動きません。
> - code-server のパスワード認証を通るため、この URL は自分しか開けません。セキュリティグループで 8081 番などのポートを開ける必要はありません。
> - code-server 自体がホストの 8080 番を使っています。このため、手順書ではホスト側のポートに 8081 以上を使います。
> - 自分の PC の Docker で実施する場合は、手順書どおり `http://localhost:8081/` を開きます。

## フォルダ構成

```
module2/
├── README.md      このファイル
├── app.env        手順 5 で使う環境変数ファイル
├── app/           ハンズオンで使うアプリ(module1/solution と同じ内容。Dockerfile はまだない)
└── solution/      Dockerfile を追加した完成形(答え合わせ用。モジュール 3 はこちらを基に進める)
```

## 計測記録シート

手順の中で計測した値を、配布の Excel ファイル(`handson-record-sheet.xlsx`)の「モジュール2」シートに記録してください。次の表は、そのシートと同じ項目です。モジュール 3 では、この値が v1 の列に自動で入り、改善後の値と比べます。

`handson-record-sheet.xlsx` は、自分の PC の Excel で開いて使います。ブラウザーで https://github.com/tetsuo-nobe/ContainerTraining/raw/main/handson-record-sheet.xlsx を開くと、ダウンロードできます。code-server のファイル一覧で、リポジトリのフォルダにあるファイルを右クリックして「Download」を選んでも取り出せます。

| 計測項目 | モジュール 2 (素朴な Dockerfile) |
|---|---|
| イメージサイズ | |
| レイヤー数 | |
| ビルド時間(キャッシュなし) | |
| ビルド時間(ソースを 1 行変えて再ビルド) | |

---

## 手順 1: 準備

`cd module2/app` のように、フォルダを移動するコマンドは、**リポジトリのルート(`ContainerTraining` フォルダ)を基準**にしています。まず、今いるフォルダを確認します。

```bash
pwd
```

表示されたパスが `ContainerTraining` で終わっていれば、リポジトリのルートにいます。モジュール 1 の続きで、`.../ContainerTraining/module1/app` にいる場合は、リポジトリのルートまで戻ります。

```bash
cd ../..
```

リポジトリのルートから、`module2/app` ディレクトリに移動します。以降のコマンドは、特に断りがなければ `app/` で実行します。

```bash
cd module2/app
```

ベースイメージを先にダウンロードしておきます。手順 7 でビルド時間を計測するとき、ダウンロード時間が含まれないようにするためです。

```bash
docker pull maven:3.9.16-eclipse-temurin-21
```

> [!NOTE]
> **ベースイメージについて**: `maven:3.9.16-eclipse-temurin-21` は Docker 公式イメージで、Ubuntu の上に Eclipse Temurin の JDK 21 と Maven 3.9.16 が入っています。
> ホストに JDK や Maven がなくても、このイメージの中でアプリをビルドできます。タグにバージョンを明記して、いつビルドしても同じベースイメージになるようにしています(タグとダイジェストによる固定はモジュール 5 で詳しく扱います)。

## 手順 2: Dockerfile を書く

`app/` ディレクトリに、`Dockerfile` という名前(拡張子なし)のファイルを作り、次の内容を書きます。

```dockerfile
# ベースイメージ: Maven と JDK 21 が入った公式イメージ(Ubuntu ベース)
FROM maven:3.9.16-eclipse-temurin-21

# 以降の命令を実行するディレクトリ(なければ作成される)
WORKDIR /app

# ビルドコンテキスト(docker build に渡したディレクトリ)の内容をすべてコピーする
COPY . .

# アプリをビルドして target/app.jar を作る
RUN mvn -B package -DskipTests

# 画面タイトルの既定値。docker run -e APP_TITLE=... で上書きできる
ENV APP_TITLE="ToDo App (Docker)"

# アプリが待ち受けるポートの宣言(ドキュメントとしての役割。ポートは公開されない)
EXPOSE 8081

# コンテナ起動時に実行するコマンド(exec 形式)
CMD ["java", "-jar", "target/app.jar"]
```

> [!WARNING]
> **Windows の注意**: メモ帳で保存すると `Dockerfile.txt` になることがあります。エクスプローラーで拡張子を表示して確認してください。

各命令の役割は次のとおりです。

| 命令 | 役割 | この Dockerfile での使い方 |
|---|---|---|
| `FROM` | ベースイメージを指定する。Dockerfile の最初の命令 | JDK と Maven が入ったイメージから始める |
| `WORKDIR` | 以降の `COPY`、`RUN`、`CMD` の作業ディレクトリを決める | `/app` で作業する |
| `COPY` | ビルドコンテキストのファイルをイメージにコピーする | `app/` の中身を `/app` にコピーする |
| `RUN` | ビルド時にコマンドを実行し、結果をレイヤーとして保存する | `mvn package` で JAR を作る |
| `ENV` | 環境変数を設定する。ビルド時とコンテナ実行時の両方で有効 | 画面タイトルの既定値を設定する |
| `EXPOSE` | コンテナが待ち受けるポートを宣言する | 8081 を宣言する(公開は `docker run -p` で行う) |
| `CMD` | コンテナ起動時に実行する既定のコマンド | `java -jar` でアプリを起動する |

> [!NOTE]
> **`RUN` と `CMD` の違い**: `RUN` はイメージをビルドするときに 1 回だけ実行されます。`CMD` はコンテナを起動するたびに実行されます。
>
> **`CMD` の書き方**: `CMD ["java", "-jar", "target/app.jar"]` のような JSON 配列の書き方を exec 形式と呼びます。`CMD java -jar target/app.jar` と書く shell 形式との違いは、モジュール 6 で扱います。この教材では exec 形式を使います。

## 手順 3: イメージをビルドする

```bash
docker build -t todo-app:v1 .
```

| 指定 | 意味 |
|---|---|
| `-t todo-app:v1` | イメージに `todo-app` という名前と `v1` というタグを付ける |
| `.` | ビルドコンテキスト。カレントディレクトリ(`app/`)の内容が Docker に送られ、`COPY` の対象になる |

`RUN mvn -B package -DskipTests` のステップで、Maven が依存ライブラリをダウンロードするため数分かかります。
完了したら、イメージができたことを確認します。

```bash
docker image ls todo-app
```

`SIZE` 列の値を、計測記録シートの「イメージサイズ」に記録します。

## 手順 4: コンテナを起動する

### 4-1. 起動してブラウザーで確認する

```bash
docker run -d --name todo -p 8081:8081 todo-app:v1
```

| 指定 | 意味 |
|---|---|
| `-d` | バックグラウンドで実行する |
| `--name todo` | コンテナに `todo` という名前を付ける |
| `-p 8081:8081` | ホストの 8081 番ポートを、コンテナの 8081 番ポートに転送する(`ホスト側:コンテナ側`) |

起動状態を確認します。

```bash
docker ps
```

ブラウザーで `http://localhost:8081/` (code-server 環境では `https://<code-server のドメイン>/proxy/8081/`)を開き、ToDo を追加できることを確認します。
画面のタイトルが Dockerfile の `ENV` で設定した `ToDo App (Docker)` になっていることを確認します。

API でも確認します。

```bash
curl http://localhost:8081/api/info
```

`hostname` には、ホスト PC の名前ではなくコンテナ ID(12 文字の英数字)が表示されます。`docker ps` の `CONTAINER ID` 列と比べてみてください。

### 4-2. ログを確認する

```bash
docker logs todo
```

Spring Boot の起動ログと、ToDo を追加したときのログが表示されます。モジュール 1 でログを標準出力に出すように直したため、`docker logs` で読めます。

ログを出し続けて表示するには `-f` を付けます。画面から ToDo を追加し、ログが追加されることを確認したら `Ctrl+C` で表示を終了します(コンテナは停止しません)。

```bash
docker logs -f todo
```

### 4-3. コンテナの中を確認する

`docker exec` で、動いているコンテナの中でコマンドを実行できます。

```bash
docker exec todo pwd
docker exec todo ls -la /app
docker exec todo whoami
```

次の点を確認し、気づいたことをメモしてください。モジュール 3 以降で扱います。

| 確認すること | 気づいてほしい点 | 扱うモジュール |
|---|---|---|
| `pwd` の結果 | `WORKDIR` で指定した `/app` になっている | - |
| `/app` の中身 | 実行に不要なソースコード(`src/`)や Maven Wrapper もイメージに入っている | 3, 4 |
| `whoami` の結果 | `root` で実行されている | 5 |

### 4-4. 停止して削除する

```bash
docker stop todo
docker rm todo
```

> [!NOTE]
> コンテナを削除すると、追加した ToDo も消えます。モジュール 1 で、データはプロセス(コンテナ)の中に持たない前提に直したためです。

## 手順 5: ポートと環境変数の渡し方を確認する

### 5-1. ホスト側のポートを変える

```bash
docker run -d --name todo -p 9090:8081 todo-app:v1
```

ブラウザーで `http://localhost:9090/` (code-server 環境では `/proxy/9090/`)を開き、画面が表示されることを確認します。コンテナの中のアプリは 8081 番で待ち受けたままで、ホストの 9090 番から転送されています。

```bash
docker port todo
docker rm -f todo
```

`docker rm -f` は、動いているコンテナを停止してから削除します。

### 5-2. 環境変数でタイトルとアプリのポートを変える

`-e` で、コンテナに環境変数を渡します。このコマンドでは、2 つの環境変数を渡します。

| 環境変数 | Dockerfile での扱い | `-e` で渡したときの動き |
|---|---|---|
| `APP_TITLE` | `ENV APP_TITLE="ToDo App (Docker)"` で、既定値を設定している | Dockerfile の `ENV` の値が、`-e` の値で**上書き**される |
| `PORT` | 設定していない | アプリの設定(`application.properties` の `server.port=${PORT:8081}`)が、`PORT` を読み取る。渡さないときは、既定値の 8081 が使われる |

```bash
docker run -d --name todo -e APP_TITLE="My ToDo" -e PORT=9000 -p 9000:9000 todo-app:v1
```

ブラウザーで `http://localhost:9000/` (code-server 環境では `/proxy/9000/`)を開き、タイトルが `My ToDo` になっていることを確認します。今度はコンテナの中のアプリが 9000 番で待ち受けています。

コンテナに設定された環境変数は、次のコマンドで確認できます。

```bash
docker exec todo env
```

出力の中に、`APP_TITLE=My ToDo` と `PORT=9000` があることを確認します。確認したら、コンテナを削除します。

```bash
docker rm -f todo
```

### 5-3. ポートの指定がずれるとどうなるか

アプリの待ち受けポート(`PORT`)と、`-p` のコンテナ側ポートをわざとずらします。

```bash
docker run -d --name todo -e PORT=9000 -p 8081:8081 todo-app:v1
docker ps
```

`docker run` は成功し、`docker ps` でコンテナが動いている(`STATUS` が `Up`)ことを確認できます。ポートの指定がずれていても、Docker はエラーにしません。

十数秒待ってアプリの起動が終わってから、API を呼び出します。

```bash
curl http://localhost:8081/api/info
```

接続はできても応答がなく、`curl: (52) Empty reply from server` や `curl: (56) Recv failure` のようなエラーになります。アプリは 9000 番で待ち受けていますが、`-p 8081:8081` はホストの 8081 番をコンテナの 8081 番に転送しているためです。

ブラウザーで `http://localhost:8081/` (code-server 環境では `/proxy/8081/`)を開いても、画面は表示されません。code-server 環境では、ページに `read ECONNRESET` と表示されます。これは、code-server のポートプロキシが 8081 番に転送したものの、接続を切られたことを示すエラーです。この手順では想定どおりの結果です。

ログを確認します。

```bash
docker logs todo
```

アプリが `Tomcat started on port 9000` と出力していることを確認したら、コンテナを削除します。

```bash
docker rm -f todo
```

> [!NOTE]
> **`EXPOSE` について**: Dockerfile に `EXPOSE 8081` と書いても、アプリが 8081 番で待ち受けるわけではありません。また、`EXPOSE` だけではホストからは接続できません。`EXPOSE` は「このイメージは 8081 番を使う」というドキュメントで、実際の転送は `-p` で指定します。
> `docker run -P`(大文字)を使うと、`EXPOSE` で宣言したポートが、ホストの空いているポートに自動で割り当てられます。興味があれば次のコマンドで試してください。最後の `docker rm -f todo` を忘れると、5-4 で同じ名前のコンテナを起動できなくなります。
>
> ```bash
> docker run -d --name todo -P todo-app:v1
> docker port todo
> docker rm -f todo
> ```

### 5-4. 環境変数をファイルで渡す

環境変数が多い場合は、`--env-file` でファイルから渡せます。`module2/app.env` を開いて内容を確認します。

```
APP_TITLE=ToDo App (env-file)
PORT=8081
```

`app/` の 1 つ上のディレクトリにあるファイルを指定して起動します。

```bash
docker run -d --name todo --env-file ../app.env -p 8081:8081 todo-app:v1
```

十数秒待ってアプリの起動が終わってから、API を呼び出します。

```bash
curl http://localhost:8081/api/info
```

タイトルが `ToDo App (env-file)` になっていることを確認したら、コンテナを削除します。

```bash
docker rm -f todo
```

> [!CAUTION]
> `app.env` を `app/` の中に置かなかったのは、`COPY . .` でイメージにコピーされてしまうからです。環境変数ファイルにパスワードなどのシークレットを書くと、イメージに残ります。ビルドコンテキストから除外する方法はモジュール 3 で、シークレットの安全な扱い方はモジュール 5 で扱います。

## 手順 6: 同じイメージから複数のコンテナを起動する

同じイメージから、タイトルとポートが異なる 2 つのコンテナを起動します。

```bash
docker run -d --name todo-a -e APP_TITLE="Team A" -p 8081:8081 todo-app:v1
docker run -d --name todo-b -e APP_TITLE="Team B" -p 8082:8081 todo-app:v1
```

ブラウザーで `http://localhost:8081/` と `http://localhost:8082/` (code-server 環境では `/proxy/8081/` と `/proxy/8082/`)を開き、次の点を確認します。

- タイトルがそれぞれ `Team A`、`Team B` になっている
- `hostname` がコンテナごとに異なる
- `Team A` で追加した ToDo は、`Team B` には表示されない(各コンテナが別々のメモリを持つ)

> [!NOTE]
> 1 つのイメージを、環境変数を変えるだけで異なる環境や用途に使い回せます。これがモジュール 1 で設定を環境変数に出した理由です。
> 一方、データは各コンテナの中にあるため、コンテナ間で共有されません。複数のコンテナで同じデータを扱うには、データベースなどの外部サービスに保存する必要があります。

確認したら削除します。

```bash
docker rm -f todo-a todo-b
```

## 手順 7: イメージサイズとビルド時間を計測する

この素朴な Dockerfile の特徴を数値で確認し、計測記録シートに記録します。

### 7-1. レイヤーを確認する

```bash
docker history todo-app:v1
```

上の行ほど新しいレイヤーです。`COPY . .` と `RUN mvn -B package -DskipTests` で作られたレイヤーのサイズを確認します。`RUN` のレイヤーには、作成した JAR のほかに、Maven がダウンロードした依存ライブラリ(`/root/.m2`)も含まれます。

`SIZE` が 0B 以外の行の数を、計測記録シートの「レイヤー数」に記録します。ベースイメージのレイヤーも含みます。

### 7-2. キャッシュなしでビルド時間を計測する

`--no-cache` を付けると、キャッシュを使わずにすべての命令を実行し直します。

```bash
# Linux / macOS
time docker build --no-cache -t todo-app:v1 .
```

```powershell
# Windows (PowerShell)
Measure-Command { docker build --no-cache -t todo-app:v1 . | Out-Default } | Select-Object TotalSeconds
```

表示された時間(bash は `real`、PowerShell は `TotalSeconds`)を、「ビルド時間(キャッシュなし)」に記録します。

### 7-3. ソースを 1 行変えて再ビルドする

アプリの開発中は、ソースを少し直してはビルドすることを繰り返します。そのときのビルド時間を計測します。

`src/main/resources/static/index.html` を開き、入力欄のプレースホルダーを変更します。

```html
<!-- 変更前 -->
<input type="text" id="input" placeholder="やることを入力" required>

<!-- 変更後 -->
<input type="text" id="input" placeholder="やることを入力してください" required>
```

今度は `--no-cache` を付けずにビルドします。

```bash
# Linux / macOS
time docker build -t todo-app:v1 .
```

```powershell
# Windows (PowerShell)
Measure-Command { docker build -t todo-app:v1 . | Out-Default } | Select-Object TotalSeconds
```

時間を「ビルド時間(ソースを 1 行変えて再ビルド)」に記録します。

ビルドのログを見ると、`WORKDIR` までは `CACHED` と表示されますが、`COPY . .` 以降はすべて実行し直されています。HTML を 1 行変えただけなのに、Maven は依存ライブラリをすべてダウンロードし直しています。7-2 の時間とあまり変わらないはずです。

> [!NOTE]
> **なぜか**: `COPY . .` はアプリのファイルをすべてコピーします。どれか 1 つのファイルが変わると、このレイヤーのキャッシュが使えなくなり、それ以降の命令もすべて実行し直されます。
> この問題の解決方法は、モジュール 3 で扱います。

## 手順 8: 後片付け

コンテナが残っていないことを確認します。

```bash
docker ps -a
```

`todo-app:v1` イメージは、モジュール 4 でサイズを比較するために**削除せずに残しておきます**。イメージが残っていることを確認します。

```bash
docker image ls todo-app
```

`REPOSITORY` が `todo-app`、`TAG` が `v1` の行が表示されれば問題ありません。

`index.html` の変更は元に戻しておきます。Git で管理している場合は次のコマンドで戻せます。

```bash
git restore src/main/resources/static/index.html
```

## まとめ

| 学んだこと | 内容 |
|---|---|
| Dockerfile の基本命令 | `FROM`、`WORKDIR`、`COPY`、`RUN`、`ENV`、`EXPOSE`、`CMD` |
| ビルドと実行 | `docker build -t 名前:タグ .` でビルドし、`docker run` で起動する |
| ポートの公開 | `-p ホスト側:コンテナ側` で転送する。`EXPOSE` は宣言だけ |
| 環境変数の渡し方 | `ENV` で既定値、`-e` や `--env-file` で実行時に上書き |
| 素朴な Dockerfile の問題 | イメージが大きい、ソースを少し変えるだけで依存ライブラリから再取得する、不要なファイルが入る、root で動く |

## トラブルシューティング

| 症状 | 対処 |
|---|---|
| `Cannot connect to the Docker daemon` | Docker Desktop が起動しているか確認します |
| `failed to read dockerfile: open Dockerfile: no such file or directory` | `app/` ディレクトリで実行しているか、ファイル名が `Dockerfile`(拡張子なし)か確認します |
| `Bind for 0.0.0.0:8081 failed: port is already allocated` | 同じポートを使うコンテナが残っています。`docker ps -a` で確認し、`docker rm -f` で削除します。モジュール 1 のアプリがホストで動いていないかも確認します |
| `Conflict. The container name "/todo" is already in use` | 同じ名前のコンテナが残っています。`docker rm -f todo` で削除します |
| `mvn package` で依存ライブラリのダウンロードに失敗する | プロキシ環境の場合、Maven のプロキシ設定が必要です。講師に確認してください |
| ブラウザーで画面が表示されない | `docker logs todo` で `Started TodoApplication` が出ているか確認します。起動に数秒〜十数秒かかります。code-server 環境では、URL が `/proxy/<ポート>/` の形になっているか確認します |
| 画面は表示されるが、ToDo の一覧や追加が動かない | code-server 環境で、URL の最後の `/` が抜けています。`/proxy/8081/` のように `/` で終わる URL を開きます |
