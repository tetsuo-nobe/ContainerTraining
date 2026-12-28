# ハンズオン 3: イメージビルドの効率化

## 目的

モジュール 2 の素朴な Dockerfile は、ソースを 1 行変えるだけで依存ライブラリのダウンロードからやり直していました。
このハンズオンでは、レイヤーキャッシュが効く条件と効かなくなる条件を確かめ、次の 3 つの方法で再ビルドの時間を短くしたり、イメージを小さくしたりします。

1. `.dockerignore` で、ビルドに不要なファイルをビルドコンテキストから除外する
2. 依存ライブラリの取得を先に、ソースのコピーを後にする
3. マルチステージビルドで、ビルド用と実行用のイメージを分ける

BuildKit のキャッシュマウントは、実際には試さず、考え方だけを説明します(手順 4 の「参考トピック」)。

改善の前後でビルド時間を計測し、効果を数値で確認します。

## 所要時間

約 60 分

## 前提

- モジュール 2 を終えていて、`todo-app:v1` イメージが残っていること
- Docker が使えること(トレーニングの開発環境の code-server、Docker Desktop、または Docker Engine)
- JDK 21 がインストールされていること(手順 3 でホストでもアプリをビルドします)
- `curl` が使えること(Windows の PowerShell では `curl.exe` と入力します)
- ブラウザーでアプリを開く方法は、モジュール 2 の「ブラウザーでアプリを開く方法」を参照してください。code-server 環境では `https://<code-server のドメイン>/proxy/<ポート>/` を使います

## フォルダ構成

```
module3/
├── README.md        このファイル
├── app/             ハンズオンで使うアプリ(module2/solution と同じ内容。素朴な Dockerfile を含む)
└── solution/        完成形(答え合わせ用。モジュール 4 はこちらを基に進める)
    ├── Dockerfile           手順 5 のマルチステージビルド(完成形)
    ├── .dockerignore        手順 3 で作るファイル
    └── dockerfiles/
        ├── Dockerfile.v3             手順 4 の Dockerfile
        └── Dockerfile.cache-mount    手順 4 の「参考トピック」で使う参考用の Dockerfile(実行しない)
```

## このハンズオンで作るイメージ

| タグ | 内容 | 手順 |
|---|---|---|
| `todo-app:v1` | モジュール 2 の素朴な Dockerfile。**このハンズオンでは作り直さず、そのまま残す** | (モジュール 2) |
| `todo-app:cache-test` | 手順 2〜3 でキャッシュの動きを確かめるための一時的なイメージ。手順 7 で削除する | 手順 2、3 |
| `todo-app:v2` | v1 に `.dockerignore` を追加 | 手順 3 |
| `todo-app:v3` | 依存ライブラリの取得とソースのコピーを分ける | 手順 4 |
| `todo-app:v4` | v3 をマルチステージビルドにする | 手順 5 |

## 計測記録シート

Excel ファイル(`handson-record-sheet.xlsx`)の「モジュール3」シートに記録します。v1 の列には、「モジュール2」シートの値が自動で入ります。このハンズオンで計測した値を、v3、v4 の列に記録します。次の表は、そのシートと同じ項目です。

| 計測項目 | v1 (モジュール 2 の値) | v3 | v4 |
|---|---|---|---|
| ビルド時間(ソースを 1 行変えて再ビルド) | | | |
| イメージサイズ | | | |
| ビルド時間(キャッシュなし) | | (計測しない) | |
| レイヤー数 | | (計測しない) | |

「ビルド時間(キャッシュなし)」と「レイヤー数」は、出発点の v1 と到達点の v4 だけを手順 6 で計測します。
ビルド時間は、Linux / macOS では `time` の `real`、Windows では `Measure-Command` の `TotalSeconds` を記録します。
---

## 手順 1: 準備

`cd module3/app` のように、フォルダを移動するコマンドは、**リポジトリのルート(`ContainerTraining` フォルダ)を基準**にしています。まず、今いるフォルダを確認します。

```bash
pwd
```

表示されたパスが `ContainerTraining` で終わっていれば、リポジトリのルートにいます。モジュール 2 の続きで、`.../ContainerTraining/module2/app` にいる場合は、リポジトリのルートまで戻ります。

```bash
cd ../..
```

リポジトリのルートから、`module3/app` ディレクトリに移動します。以降のコマンドは、特に断りがなければ `app/` で実行します。

```bash
cd module3/app
```

モジュール 2 で作ったイメージが残っていることを確認します。

```bash
docker image ls todo-app
```

このハンズオンでは、ファイルを変更してから再ビルドする操作を何度も行います。毎回同じように変更できるよう、次のコマンドを使います。ファイルの末尾に、その時刻を書いたコメントを 1 行追加します。

| 操作 | Linux / macOS | Windows (PowerShell) |
|---|---|---|
| ソースを 1 行変える | `echo '<!--' "$(date)" '-->' >> src/main/resources/static/index.html` | `Add-Content src\main\resources\static\index.html "<!-- $(Get-Date -Format o) -->"` |

追加したコメントは、手順 7 でまとめて元に戻します。

> [!WARNING]
> **Linux / macOS の注意**: bash では、`"` で囲んだ文字列の中の `!` が、コマンド履歴を呼び出す記号として扱われます。`echo "<!-- $(date) -->"` と書くと `event not found` というエラーになるため、`<!--` と `-->` は `'` で囲んでいます。

## 手順 2: レイヤーキャッシュの動きを確かめる

### 2-1. 何も変えずに再ビルドする

`app/` には、モジュール 2 の完成形の Dockerfile が入っています。まず 1 回ビルドします。モジュール 2 とはビルドコンテキストの中身(Dockerfile のコメントなど)が少し違うため、`COPY . .` 以降が実行され、数分かかることがあります。

```bash
docker build -t todo-app:cache-test .
```

何も変えずに、もう一度ビルドします。

```bash
# Linux / macOS
time docker build -t todo-app:cache-test .
```

```powershell
# Windows (PowerShell)
Measure-Command { docker build -t todo-app:cache-test . | Out-Default } | Select-Object TotalSeconds
```

すべてのステップに `CACHED` と表示され、数秒で終わります。Docker は、命令とその入力(コピーするファイルの内容など)が前回と同じなら、前回作ったレイヤーをそのまま使います。これをレイヤーキャッシュと呼びます。

### 2-2. ビルドに関係ないファイルを追加して再ビルドする

アプリの動作には関係ないメモファイルを `app/` に作り、再ビルドします。

```bash
# Linux / macOS
echo "作業メモ" > memo.txt
time docker build -t todo-app:cache-test .
```

```powershell
# Windows (PowerShell)
Set-Content memo.txt "作業メモ"
Measure-Command { docker build -t todo-app:cache-test . | Out-Default } | Select-Object TotalSeconds
```

`COPY . .` 以降がすべて実行し直され、Maven が依存ライブラリをダウンロードし直します。`COPY . .` はビルドコンテキストのファイルをすべてコピーするため、どれか 1 つでもファイルが増えたり変わったりすると、このレイヤーのキャッシュが使えなくなります。あるレイヤーのキャッシュが使えなくなると、それより後の命令もすべて実行し直されます。

| キャッシュが使われる | キャッシュが使えなくなる |
|---|---|
| 命令の文字列が前回と同じ | 命令の文字列を変えた(`RUN` のオプションを変えたなど) |
| `COPY` するファイルの内容が前回と同じ | `COPY` するファイルが 1 つでも増えた、または変わった |
| それより前のレイヤーがすべてキャッシュから使われた | それより前のレイヤーが 1 つでも実行し直された |

確認したらメモファイルを削除します。

```bash
# Linux / macOS
rm memo.txt
```

```powershell
# Windows (PowerShell)
Remove-Item memo.txt
```

## 手順 3: `.dockerignore` でビルドコンテキストを絞る

### 3-1. ホストでビルドした成果物がビルドコンテキストに入る

開発中は、ホストでもアプリをビルドして動作を確かめることがあります。ホストでビルドすると、`target/` ディレクトリに JAR やクラスファイルができます。

```bash
# Linux / macOS
./mvnw -q package -DskipTests
ls -lh target/app.jar
```

```powershell
# Windows (PowerShell)
.\mvnw.cmd -q package -DskipTests
Get-Item target\app.jar
```

この状態でイメージをビルドします。

```bash
# Linux / macOS
time docker build -t todo-app:cache-test .
```

```powershell
# Windows (PowerShell)
Measure-Command { docker build -t todo-app:cache-test . | Out-Default } | Select-Object TotalSeconds
```

ビルドのログの `[internal] load build context` の行で、`transferring context:` の後にビルドコンテキストのサイズが表示されます。`target/` の分だけ大きくなり、`COPY . .` 以降も実行し直されます。

イメージの中を確認すると、ホストでビルドした `target/` や Maven Wrapper もコピーされていることがわかります。

```bash
docker run --rm todo-app:cache-test ls -la /app
```

> [!NOTE]
> `docker run --rm` は、コマンドが終わったらコンテナを自動で削除します。`CMD` の代わりに、イメージ名の後に書いたコマンド(`ls -la /app`)がコンテナの中で実行されます。

### 3-2. `.dockerignore` を作る

`app/` に `.dockerignore` という名前のファイルを作り、次の内容を書きます。`.dockerignore` に書いたファイルやディレクトリは、ビルドコンテキストから除外され、Docker に送られなくなります。

```
# ビルドコンテキストから除外するファイル
# ここに書いたファイルは Docker に送られず、COPY の対象にもならない

# ホストでビルドした成果物(イメージの中で改めてビルドする)
target/

# Maven Wrapper(イメージの中の mvn を使うため不要)
mvnw
mvnw.cmd
.mvn/

# Docker 関連のファイル
Dockerfile
Dockerfile.*
dockerfiles/
.dockerignore

# Git とエディターの設定
.git/
.gitignore
.vscode/
.idea/

# ドキュメント
*.md

# 環境変数ファイル(シークレットを含むおそれがある)
*.env
.env

# アプリが実行時に作るファイル
logs/
data/
```

> [!WARNING]
> **Windows の注意**: メモ帳で保存すると `.dockerignore.txt` になることがあります。エクスプローラーで拡張子を表示して確認してください。

> [!NOTE]
> `Dockerfile` を除外しても、`docker build` は Dockerfile を別に読み込むので、ビルドはできます。除外しておくと、Dockerfile のコメントを直しただけで `COPY . .` のキャッシュが使えなくなることを防げます。

### 3-3. `.dockerignore` の効果を確かめる

Dockerfile は変えずに、`todo-app:v2` としてビルドします。

```bash
# Linux / macOS
time docker build -t todo-app:v2 .
```

```powershell
# Windows (PowerShell)
Measure-Command { docker build -t todo-app:v2 . | Out-Default } | Select-Object TotalSeconds
```

`transferring context:` のサイズが小さくなったことを確認します。イメージの中も確認します。

```bash
docker run --rm todo-app:v2 ls -la /app
```

`/app` にあるのは `pom.xml`、`src/`、イメージの中でビルドした `target/` だけになります。

ホストでもう一度ビルドしてから、イメージを再ビルドします。

```bash
# Linux / macOS
./mvnw -q package -DskipTests
time docker build -t todo-app:v2 .
```

```powershell
# Windows (PowerShell)
.\mvnw.cmd -q package -DskipTests
Measure-Command { docker build -t todo-app:v2 . | Out-Default } | Select-Object TotalSeconds
```

`target/` の中身が変わっても、ビルドコンテキストから除外されているため、すべてのステップが `CACHED` になります。

> [!NOTE]
> `.dockerignore` で防げるのは、ビルドに関係ないファイルによるキャッシュの無効化です。`src/` のソースを変えれば、`COPY . .` 以降はやはり実行し直され、依存ライブラリをダウンロードし直します。これを手順 4 で直します。

## 手順 4: 依存ライブラリの取得とソースのコピーを分ける

### 4-1. Dockerfile を書き換える

ソースは頻繁に変わりますが、依存ライブラリを定義した `pom.xml` はあまり変わりません。変わりにくいものを先に、変わりやすいものを後に置くと、キャッシュが使われる範囲が広がります。

`app/Dockerfile` をエディターで開きます。書き換えるのは、`WORKDIR /app` と `ENV APP_TITLE=...` の間にある、次の部分です(コメントを含めて 5 行)。

```dockerfile
# ビルドコンテキスト(docker build に渡したディレクトリ)の内容をすべてコピーする
COPY . .

# アプリをビルドして target/app.jar を作る
RUN mvn -B package -DskipTests
```

この 5 行を削除し、同じ場所に次の内容を貼り付けます。

```dockerfile
# (1) 依存関係を定義した pom.xml だけを先にコピーする
COPY pom.xml .

# (2) 依存ライブラリを取得する(pom.xml が変わらない限り、キャッシュが使われる)
RUN mvn -B dependency:go-offline

# (3) ソースコードをコピーする(ソースを変えても、ここから下だけが実行し直される)
COPY src ./src

# (4) アプリをビルドする
RUN mvn -B package -DskipTests
```

`FROM`、`WORKDIR`、`ENV`、`EXPOSE`、`CMD` の行は変えません。書き換えた後の Dockerfile 全体は次のようになります。

```dockerfile
# モジュール2: 素朴な Dockerfile
# 以降のモジュールで改善するときの比較の基準にする。

# ベースイメージ: Maven と JDK 21 が入った公式イメージ(Ubuntu ベース)
FROM maven:3.9.16-eclipse-temurin-21

# 以降の命令を実行するディレクトリ(なければ作成される)
WORKDIR /app

# (1) 依存関係を定義した pom.xml だけを先にコピーする
COPY pom.xml .

# (2) 依存ライブラリを取得する(pom.xml が変わらない限り、キャッシュが使われる)
RUN mvn -B dependency:go-offline

# (3) ソースコードをコピーする(ソースを変えても、ここから下だけが実行し直される)
COPY src ./src

# (4) アプリをビルドする
RUN mvn -B package -DskipTests

# 画面タイトルの既定値。docker run -e APP_TITLE=... で上書きできる
ENV APP_TITLE="ToDo App (Docker)"

# アプリが待ち受けるポートの宣言(ドキュメントとしての役割。ポートは公開されない)
EXPOSE 8081

# コンテナ起動時に実行するコマンド(exec 形式)
CMD ["java", "-jar", "target/app.jar"]
```

変更前と比べると、`COPY . .` が `COPY pom.xml .` と `COPY src ./src` の 2 つに分かれ、その間に `RUN mvn -B dependency:go-offline` が入りました。

| 命令 | 役割 |
|---|---|
| `COPY pom.xml .` | 依存関係を定義した `pom.xml` だけをコピーする |
| `RUN mvn -B dependency:go-offline` | `pom.xml` に書かれた依存ライブラリと Maven のプラグインをダウンロードする。`pom.xml` が変わらない限りキャッシュが使われる |
| `COPY src ./src` | ソースコードをコピーする |
| `RUN mvn -B package -DskipTests` | ダウンロード済みのライブラリを使ってビルドする(変更前と同じ命令) |

書き換えた後の Dockerfile の命令は、`solution/dockerfiles/Dockerfile.v3` と同じです(コメントの書き方は少し違います)。
### 4-2. ビルドして、ソースを変えて再ビルドする

`todo-app:v3` としてビルドします。初回は依存ライブラリのダウンロードがあるので時間がかかります。

```bash
docker build -t todo-app:v3 .
```

ソースを 1 行変えて再ビルドし、時間を計測します。

```bash
# Linux / macOS
echo '<!--' "$(date)" '-->' >> src/main/resources/static/index.html
time docker build -t todo-app:v3 .
```

```powershell
# Windows (PowerShell)
Add-Content src\main\resources\static\index.html "<!-- $(Get-Date -Format o) -->"
Measure-Command { docker build -t todo-app:v3 . | Out-Default } | Select-Object TotalSeconds
```

ログで、`COPY pom.xml .` と `RUN mvn -B dependency:go-offline` が `CACHED` になり、`COPY src ./src` から後だけが実行されていることを確認します。時間を計測記録シートの「ソースを 1 行変えて再ビルド」の v3 の列に記録します。

イメージのサイズも確認し、「イメージサイズ」の v3 の列に記録します。

```bash
docker image ls todo-app
```

記録した値は、Excel の「モジュール3」シートの v1 の列(モジュール 2 の値が、自動で入っています)と比べます。期待される値は、次のとおりです。

| 記録する項目 | v1 と比べた、期待される値 | 理由 |
|---|---|---|
| ビルド時間(ソースを 1 行変えて再ビルド) | **v1 より短い** | v1 は、ソースを 1 行変えただけでも、`COPY . .` 以降をすべてやり直し、依存ライブラリをダウンロードし直します。v3 は、依存ライブラリのレイヤーが `CACHED` になるため、ソースのコピーとビルドだけを行います |
| イメージサイズ | **v1 と、大きくは変わらない** | どちらも、JDK と Maven を含むイメージです。このハンズオンで変えたのは、命令の順序だけで、ベースイメージが、サイズの大部分を占めます |

時間の差の大きさは、v1 の時間や、ネットワークの速さによって変わります。例えば、v1 が 16 秒だった環境でも、v3 は、それより短くなるはずです。短くならない場合は、ログで、`COPY pom.xml .` と `RUN mvn -B dependency:go-offline` が `CACHED` になっているかを、確認します。

> [!NOTE]
> `mvn package` のステップで、まだいくつかのファイルがダウンロードされることがあります。`dependency:go-offline` は、ビルドの途中で必要になる一部のプラグインを事前に取得できないためです。それでも、ダウンロードの量は v1 より大きく減ります。

---

> [!IMPORTANT]
> **参考トピック(ハンズオンでは実施しません)**
>
> **この枠から、「参考トピックはここまでです」と書かれた枠までは、ハンズオンの手順ではありません。**
> 手順 4-2 の続きとして、ビルドの効率化の「次の一手」を紹介する読み物です。コマンドを実行する必要はありません。講師の説明を聞きながら、読み進めてください。
> 手順 5 に進むときは、手順 4-2 まで終えている状態から始めます。

### 参考 1. `pom.xml` を変えると、依存ライブラリをすべてダウンロードし直す

手順 4-2 で、ソースを変えても、依存ライブラリはダウンロードし直されないことを確認しました。一方、依存ライブラリを追加したり、バージョンを上げたりすると、`pom.xml` が変わります。このときの動きを見てみます。

`pom.xml` を 1 行変えて再ビルドすると、`COPY pom.xml .` のレイヤーのキャッシュが使えなくなります。それより後の命令がすべて実行し直され、依存ライブラリをすべてダウンロードし直します。追加したのがコメント 1 行だけでも同じです。Docker にはファイルの内容が変わったことしかわからないためです。依存ライブラリを 1 つ追加しただけでも、すべてのライブラリをダウンロードし直すことになります。

自分で確かめたい場合は、次のコマンドを実行します(任意)。

<details>
<summary>確かめる場合のコマンド(開く)</summary>

```bash
# Linux / macOS
echo '<!--' "$(date)" '-->' >> pom.xml
time docker build -t todo-app:v3 .
```

```powershell
# Windows (PowerShell)
Add-Content pom.xml "<!-- $(Get-Date -Format o) -->"
Measure-Command { docker build -t todo-app:v3 . | Out-Default } | Select-Object TotalSeconds
```

手順 4-2 より時間がかかり、`COPY pom.xml .` から後がすべて実行し直されることを確認できます。確かめたあとは、手順 7 の後片付けで `pom.xml` が元に戻ります。

</details>

### 参考 2. キャッシュマウントでダウンロード済みのライブラリを再利用する

参考 1 の問題は、BuildKit の**キャッシュマウント**を使うと減らせます。キャッシュマウントは、`RUN` 命令の実行中だけ、指定したディレクトリに、ビルドをまたいで残るキャッシュを割り当てる機能です。Maven がライブラリを保存する `/root/.m2` をキャッシュにすると、`pom.xml` が変わって `RUN` 命令が実行し直されても、ダウンロード済みのライブラリは再利用されます。

Dockerfile の書き方は、`RUN` と `mvn` の間に `--mount=type=cache,target=/root/.m2` を入れるだけです。

```dockerfile
# 変更前
RUN mvn -B dependency:go-offline

# 変更後
RUN --mount=type=cache,target=/root/.m2 mvn -B dependency:go-offline
```

参考用の Dockerfile 全体は、`solution/dockerfiles/Dockerfile.cache-mount` にあります。

レイヤーキャッシュとキャッシュマウントの違いは、次のとおりです。

| 項目 | レイヤーキャッシュ | キャッシュマウント |
|---|---|---|
| 再利用されるもの | 命令の実行結果(レイヤー)全体 | 指定したディレクトリの中身 |
| 使える条件 | 命令と入力が前回とまったく同じ | 命令が実行し直されても使える |
| イメージに含まれるか | 含まれる | 含まれない |

使うときの注意点は、次のとおりです。

- BuildKit が必要です。古い Docker や、BuildKit を使わない設定では動きません。
- キャッシュはビルドするマシンの中にだけあります。別のマシンでは、また最初からダウンロードします。
- `docker build --no-cache` では、キャッシュマウントの中身は消えません。消すには `docker builder prune` を使います。

> [!NOTE]
> **参考トピックはここまでです。** 次の手順 5 から、ハンズオンに戻ります。

---
## 手順 5: マルチステージビルドで実行用のイメージを分ける

### 5-1. Dockerfile を書き換える

ここまでのイメージには、アプリの実行に必要ない JDK、Maven、ソースコードが含まれています。マルチステージビルドを使うと、1 つの Dockerfile に複数の `FROM` を書き、前のステージで作ったファイルだけを最後のイメージにコピーできます。

`app/Dockerfile` の内容をすべて削除し、次の内容に置き換えます。

```dockerfile
# ---- ビルドステージ: JDK と Maven で JAR を作る ----
FROM maven:3.9.16-eclipse-temurin-21 AS build

WORKDIR /app

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

# ---- 実行ステージ: JRE だけのイメージに JAR をコピーする ----
FROM eclipse-temurin:21.0.13_9-jre

WORKDIR /app

COPY --from=build /app/target/app.jar app.jar

ENV APP_TITLE="ToDo App (Docker)"

EXPOSE 8081

CMD ["java", "-jar", "app.jar"]
```

変更点は次のとおりです。

| 変更点 | 内容 |
|---|---|
| `FROM ... AS build` | 最初のステージに `build` という名前を付ける。このステージは最後のイメージには残らない |
| 2 つ目の `FROM eclipse-temurin:21.0.13_9-jre` | 実行用のステージ。JDK ではなく、Java の実行に必要な JRE だけのイメージを使う |
| `COPY --from=build` | `build` ステージで作った `app.jar` だけをコピーする |
| `CMD` | JAR の場所が `/app/app.jar` に変わったので、パスを `app.jar` に変える |

完成形は `solution/Dockerfile` です。

### 5-2. ビルドして確かめる

`todo-app:v4` としてビルドします。実行ステージのベースイメージを初めて使うので、そのダウンロードに時間がかかります。

```bash
docker build -t todo-app:v4 .
```

ソースを 1 行変えて再ビルドし、時間を「ソースを 1 行変えて再ビルド」の v4 の列に記録します。

```bash
# Linux / macOS
echo '<!--' "$(date)" '-->' >> src/main/resources/static/index.html
time docker build -t todo-app:v4 .
```

```powershell
# Windows (PowerShell)
Add-Content src\main\resources\static\index.html "<!-- $(Get-Date -Format o) -->"
Measure-Command { docker build -t todo-app:v4 . | Out-Default } | Select-Object TotalSeconds
```

イメージのサイズを確認し、「イメージサイズ」の v4 の列に記録します。

```bash
docker image ls todo-app
```

イメージの中に、JAR 以外のものがないことを確認します。

```bash
docker run --rm todo-app:v4 ls -la /app
docker run --rm todo-app:v4 sh -c "which mvn || echo 'mvn not found'"
```

2 つ目のコマンドで `mvn not found` と表示されれば、Maven がイメージに入っていないことを確認できます。

### 5-3. アプリが動くことを確かめる

```bash
docker run -d --name todo -p 8081:8081 todo-app:v4
```

十数秒待ってアプリの起動が終わってから、API を呼び出します。

```bash
curl http://localhost:8081/api/info
```

ブラウザーで `http://localhost:8081/` (code-server 環境では `/proxy/8081/`)を開き、ToDo を追加できることも確認します。確認したらコンテナを削除します。

```bash
docker rm -f todo
```

> [!NOTE]
> マルチステージビルドの効果は、イメージが小さくなることだけではありません。ビルドに使うツールが実行用のイメージに入らないので、攻撃に使われるおそれのあるものを減らせます。ベースイメージの選び方と軽量化はモジュール 4 で、セキュリティはモジュール 5 で詳しく扱います。

## 手順 6: 結果を比べる

ここまでの計測結果を、計測記録シートにまとめます。

### 6-1. v4 のキャッシュなしのビルド時間とレイヤー数を計測する

出発点の v1(モジュール 2 の値)と比べるために、v4 のキャッシュなしのビルド時間とレイヤー数を計測します。

```bash
# Linux / macOS
time docker build --no-cache -t todo-app:v4 .
```

```powershell
# Windows (PowerShell)
Measure-Command { docker build --no-cache -t todo-app:v4 . | Out-Default } | Select-Object TotalSeconds
```

時間を「ビルド時間(キャッシュなし)」の v4 の列に記録します。

> [!NOTE]
> v4 のキャッシュなしのビルドは、v1 より時間がかかることがあります。v1 は、Maven を 1 回(`mvn package`)実行するだけですが、v4 は、依存ライブラリの取得(`mvn dependency:go-offline`)とビルド(`mvn package`)の 2 回に分けて、Maven を実行するためです。Maven の起動が 2 回になり、`dependency:go-offline` は、ビルドに使わないものも含めて、多くのファイルをダウンロードします。さらに、実行ステージのイメージを作る処理が加わります。
> キャッシュを使わないビルドでは、この改善の効果は出ません。効果が出るのは、キャッシュが使われる再ビルドです(手順 4-2 や手順 5-2 の、ソースを 1 行だけ変えて再ビルドした時間を、v1 と比べてください)。

レイヤーを確認します。モジュール 2 と同じく、`SIZE` が 0B 以外の行の数を「レイヤー数」の v4 の列に記録します。

```bash
docker history todo-app:v1
docker history todo-app:v4
```

v4 では、実行ステージのレイヤーだけが表示されます。ビルドステージ(JDK、Maven、ソース)のレイヤーは、イメージに含まれません。

### 6-2. 計測結果を比べる

次の点を振り返ります。

| 比べるもの | 確かめること |
|---|---|
| v1 と v3 の「ビルド時間(ソースを 1 行変えて再ビルド)」 | 依存ライブラリの取得を先にすると、ソースの変更では依存ライブラリをダウンロードし直さない |
| v1 と v4 の「イメージサイズ」と「レイヤー数」 | マルチステージビルドで、JDK、Maven、ソースがイメージからなくなる |
## 手順 7: 後片付け

手順で追加したコメントを元に戻します。

```bash
git restore src/main/resources/static/index.html pom.xml
```

ホストでビルドした `target/` を削除します。

```bash
# Linux / macOS
rm -rf target
```

```powershell
# Windows (PowerShell)
Remove-Item target -Recurse -Force
```

途中の段階のイメージを削除します。`todo-app:v1` と `todo-app:v4` は、モジュール 4 でサイズを比較するために残します。

```bash
docker image rm todo-app:cache-test todo-app:v2 todo-app:v3
docker image ls todo-app
```

`todo-app:v1` と `todo-app:v4` の 2 行が表示されれば問題ありません。`todo-app:v1` は、モジュール 2 で作ったままのイメージです。

## まとめ

| 方法 | 効果 | 注意点 |
|---|---|---|
| `.dockerignore` | 不要なファイルによるキャッシュの無効化を防ぐ。ビルドコンテキストが小さくなる | ソースの変更によるキャッシュの無効化は防げない |
| 依存ライブラリの取得を先にする | ソースを変えても、依存ライブラリのレイヤーはキャッシュが使われる | 依存関係の定義(pom.xml)を変えると、全部ダウンロードし直す |
| マルチステージビルド | ビルド用のツールを実行用のイメージから除く。イメージが小さくなる | 実行ステージに必要なファイルを `COPY --from` で漏れなくコピーする |

## トラブルシューティング

| 症状 | 対処 |
|---|---|
| `./mvnw: Permission denied` | `chmod +x mvnw` を実行します |
| `./mvnw` で `JAVA_HOME is not defined` や `java: command not found` | JDK が入っていません。`java -version` で確認し、講師に連絡します |
| 手順 3-3 で、2 回目のビルドが `CACHED` にならない | `.dockerignore` のファイル名(先頭の `.` を含む。拡張子なし)と置き場所(`app/` の直下)を確認します |
| 手順 4 のビルドで `COPY src ./src` が失敗する | `app/` ディレクトリで実行しているか確認します |
| `Conflict. The container name "/todo" is already in use` | `docker rm -f todo` で削除します |
| ディスクの空きが足りない | `docker builder prune` でビルドキャッシュを、`docker image prune` でタグのないイメージを削除します |
