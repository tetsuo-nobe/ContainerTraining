# ハンズオン 4: イメージの軽量化とベースイメージ選定

## 目的

イメージのサイズは、ビルドの時間、ダウンロードの時間、保存場所の容量に影響します。
このハンズオンでは、イメージのサイズがどこから来ているのかをレイヤーごとに調べます。そのうえで、同じアプリを複数のベースイメージでビルドし、次の 3 つの観点で比べます。

- イメージのサイズ
- 起動時間
- イメージに入っているツール(シェルなど)

## 所要時間

約 40 分

## 前提

- モジュール 3 を終えていて、`todo-app:v1` と `todo-app:v4` のイメージが残っていること
- Docker が使えること(トレーニングの開発環境の code-server、Docker Desktop、または Docker Engine)
- `curl` が使えること(Windows の PowerShell では `curl.exe` と入力します)
- ブラウザーでアプリを開く方法は、モジュール 2 の「ブラウザーでアプリを開く方法」を参照してください。code-server 環境では `https://<code-server のドメイン>/proxy/<ポート>/` を使います

## フォルダ構成

```
module4/
├── README.md        このファイル
├── layer-demo/      手順 2-2 で使う、レイヤーのサイズを確かめるための Dockerfile
│   ├── Dockerfile.bad
│   └── Dockerfile.good
├── app/             ハンズオンで使うアプリ(モジュール 3 の完成形と同じ内容)
└── solution/        完成形(答え合わせ用)
    ├── Dockerfile              ベースイメージを切り替えられる Dockerfile(手順 3-1)
    └── Dockerfile.distroless   distroless 用の Dockerfile(手順 3-3)
```

## このハンズオンで作るイメージ

| タグ | ベースイメージ | 手順 |
|---|---|---|
| `todo-app:ubuntu-jdk` | `eclipse-temurin:21.0.13_9-jdk`(Ubuntu ベース、JDK) | 手順 3-2 |
| `todo-app:ubuntu-jre` | `eclipse-temurin:21.0.13_9-jre`(Ubuntu ベース、JRE) | 手順 3-2 |
| `todo-app:alpine-jre` | `eclipse-temurin:21.0.13_9-jre-alpine`(Alpine Linux ベース、JRE) | 手順 3-2 |
| `todo-app:distroless` | `gcr.io/distroless/java21-debian13`(シェルなどを含まない、Java 21) | 手順 3-3 |

> [!NOTE]
> **JDK と JRE の違い**: JDK は、Java のプログラムを作るための道具(コンパイラなど)と、実行するための部分を含みます。JRE は、実行するための部分だけです。アプリを動かすだけなら、JRE で足ります。

## 計測記録シート

Excel ファイル(`handson-record-sheet.xlsx`)の「モジュール4」シートに記録します。`todo-app:v1` と `todo-app:v4` のイメージサイズは、「モジュール2」「モジュール3」シートの値が自動で入ります(手順 4-1 で確認し直すこともできます)。次の表は、そのシートと同じ項目です。

| 計測項目 | v1 (モジュール 2) | v4 (モジュール 3) | ubuntu-jdk | ubuntu-jre | alpine-jre | distroless |
|---|---|---|---|---|---|---|
| イメージサイズ | | | | | | |
| 起動時間(ログの `Started` の秒数) | (計測しない) | (計測しない) | | | | |
| `sh` でコンテナの中に入れるか | | | | | | |
| `javac`、`curl`、`wget` の有無 | | | | | | |

---

## 手順 1: 準備

`cd module4/app` のように、フォルダを移動するコマンドは、**リポジトリのルート(`ContainerTraining` フォルダ)を基準**にしています。まず、今いるフォルダを確認します。

```bash
pwd
```

表示されたパスが `ContainerTraining` で終わっていれば、リポジトリのルートにいます。モジュール 3 の続きで、`.../ContainerTraining/module3/app` にいる場合は、リポジトリのルートまで戻ります。

```bash
cd ../..
```

リポジトリのルートから、`module4/app` ディレクトリに移動します。以降のコマンドは、特に断りがなければ `app/` で実行します。

```bash
cd module4/app
```

モジュール 3 で作ったイメージが残っていることを確認します。

```bash
docker image ls todo-app
```

次のように、`TAG` が `v1` と `v4` の 2 行が表示されます(`IMAGE ID` と `CREATED` は環境によって異なります。`SIZE` も、数 MB から数十 MB の違いが出ることがあります)。

```
REPOSITORY   TAG       IMAGE ID       CREATED          SIZE
todo-app     v4        8db287780dbf   7 minutes ago    341MB
todo-app     v1        d4d0c6a936fd   40 minutes ago   628MB
```

確認するポイントは次のとおりです。

| 確認すること | 内容 |
|---|---|
| `TAG` の列 | `v1` と `v4` がある |
| `SIZE` の列 | `v4`(マルチステージビルド)は、`v1`(モジュール 2 の素朴な Dockerfile)より小さい |

`v1` または `v4` がない場合は、モジュール 3 に戻って、該当するイメージを作ってください。

手順 3 でビルドするときに、ダウンロードを待たなくて済むよう、使うベースイメージを先にダウンロードしておきます。

```bash
docker pull eclipse-temurin:21.0.13_9-jdk
docker pull eclipse-temurin:21.0.13_9-jre
docker pull eclipse-temurin:21.0.13_9-jre-alpine
docker pull gcr.io/distroless/java21-debian13
```

## 手順 2: イメージのサイズがどこから来ているかを調べる

### 2-1. `docker history` でレイヤーごとのサイズを見る

モジュール 3 で作った `todo-app:v4` のレイヤーを確認します。

```bash
docker history todo-app:v4
```

次のような出力になります(一部の行は省略しています。`IMAGE` や `CREATED` の値は、環境によって異なります)。

```
IMAGE          CREATED          CREATED BY                                      SIZE      COMMENT
8db287780dbf   15 minutes ago   CMD ["java" "-jar" "app.jar"]                   0B        buildkit.dockerfile.v0
<missing>      15 minutes ago   EXPOSE map[8081/tcp:{}]                         0B        buildkit.dockerfile.v0
<missing>      15 minutes ago   ENV APP_TITLE=ToDo App (Docker)                 0B        buildkit.dockerfile.v0
<missing>      15 minutes ago   COPY /app/target/app.jar app.jar # buildkit     21.1MB    buildkit.dockerfile.v0
<missing>      18 minutes ago   WORKDIR /app                                    0B        buildkit.dockerfile.v0
<missing>      6 weeks ago      ENTRYPOINT ["/__cacert_entrypoint.sh"]          0B        buildkit.dockerfile.v0
<missing>      6 weeks ago      COPY --chmod=755 entrypoint.sh /__cacert_ent…   5.98kB    buildkit.dockerfile.v0
<missing>      6 weeks ago      RUN /bin/sh -c set -eux;     echo "Verifying…   0B        buildkit.dockerfile.v0
<missing>      6 weeks ago      RUN /bin/sh -c set -eux;     ARCH="$(dpkg --…   166MB     buildkit.dockerfile.v0
<missing>      6 weeks ago      ENV JAVA_VERSION=jdk-21.0.13+9                  0B        buildkit.dockerfile.v0
<missing>      6 weeks ago      RUN /bin/sh -c set -eux;     apt-get update;…   52.6MB    buildkit.dockerfile.v0
<missing>      6 weeks ago      ENV LANG=en_US.UTF-8 LANGUAGE=en_US:en LC_AL…   0B        buildkit.dockerfile.v0
<missing>      6 weeks ago      ENV PATH=/opt/java/openjdk/bin:/usr/local/sb…   0B        buildkit.dockerfile.v0
<missing>      6 weeks ago      ENV JAVA_HOME=/opt/java/openjdk                 0B        buildkit.dockerfile.v0
<missing>      7 weeks ago      umoci raw add-layer --image /home/buildd/roc…   179B      Add rock control metadata
<missing>      7 weeks ago      umoci config --image /home/buildd/rockcraft-…   0B        Set annotations
...(省略)
<missing>      7 weeks ago      umoci raw add-layer --image /home/buildd/roc…   102MB
```

見方は次のとおりです。

- **行の並び**: 上の行ほど新しいレイヤーです。一番下が、ベースイメージの一番古いレイヤーです。
- **`IMAGE` が `<missing>` の行**: 異常ではありません。一番上の行だけが、イメージ全体の ID を表し、そのほかの行は、途中のレイヤーの ID が手元にないために `<missing>` と表示されます。
- **`CREATED` の列**: 上の数行(`15 minutes ago` など)は、自分がビルドしたレイヤーです。それより下の行(`6 weeks ago` など)は、ベースイメージが作られたときのレイヤーです。
- **`SIZE` が `0B` の行**: `ENV`、`EXPOSE`、`CMD`、`WORKDIR`、`ENTRYPOINT` のように、設定だけで、ファイルを含まないレイヤーです。

`SIZE` の大きい行に注目して、何のレイヤーかを、`CREATED BY` から読み取ります。

| `SIZE` | `CREATED BY` | 何のレイヤーか |
|---|---|---|
| 166MB | `RUN ... ARCH="$(dpkg --...` | Java 本体(JRE)をダウンロードして展開したレイヤー |
| 102MB | `umoci raw add-layer ...`(一番下) | ベースの OS(Ubuntu)本体のレイヤー |
| 52.6MB | `RUN ... apt-get update;...` | Java の実行に必要な OS のパッケージ(`curl`、`wget`、`fontconfig`、`ca-certificates` など)をインストールしたレイヤー |
| 21.1MB | `COPY /app/target/app.jar app.jar` | **自分のアプリ**(JAR)のレイヤー |

この例では、イメージ全体(341MB)のうち、自分のアプリは 21.1MB で、全体の 1 割にも満たない大きさです。残りの約 9 割以上が、ベースイメージ(OS、パッケージ、Java 本体)のレイヤーです。
比較のために、モジュール 2 で作った `todo-app:v1` も見てみます。

```bash
docker history todo-app:v1
```

`COPY . .` と `RUN mvn ...` のレイヤーに、ソースや、Maven がダウンロードした依存ライブラリ(`/root/.m2`)が含まれていることが分かります。マルチステージビルド(モジュール 3)で、これらがなくなりました。

> [!NOTE]
> アプリの JAR 自体は小さいため、イメージを小さくするには、ベースイメージを軽いものに替えるのが効果的です。これを手順 3 で試します。

`<missing>` の行が多く見えても、気にする必要はありません。見るのは、`SIZE` と `CREATED BY` の 2 つの列です。

### 2-2. ファイルを削除しても、イメージは小さくならない

不要なファイルを削除してイメージを小さくするときに、よくある間違いを確かめます。`layer-demo/` には、同じ処理を 2 通りの書き方で書いた Dockerfile があります。

`layer-demo/` ディレクトリに移動します。

```bash
cd ../layer-demo
```

2 つの Dockerfile の違いを確認します。

| ファイル | 内容 |
|---|---|
| `Dockerfile.bad` | 100 MB のファイルを作る `RUN` と、削除する `RUN` が、**別々の命令** |
| `Dockerfile.good` | 作る処理と削除する処理を、**1 つの `RUN` 命令**にまとめている |

どちらもビルドします。

```bash
docker build -f Dockerfile.bad -t layer-demo:bad .
docker build -f Dockerfile.good -t layer-demo:good .
```

サイズを比べます。

```bash
docker image ls layer-demo
docker history layer-demo:bad
docker history layer-demo:good
```

`layer-demo:bad` は、`layer-demo:good` より、約 100 MB 大きくなっています。`docker history` で、`layer-demo:bad` には 100 MB 前後のレイヤーがあることを確認します。

> [!IMPORTANT]
> イメージは、レイヤーを積み重ねたものです。あるレイヤーで作ったファイルは、あとのレイヤーで削除しても、元のレイヤーに残ります。削除した効果は「見えなくなる」だけで、容量は減りません。ファイルを作る処理と、削除する処理は、同じ `RUN` 命令にまとめます。

`app/` ディレクトリに戻ります。

```bash
cd ../app
```

## 手順 3: 複数のベースイメージでビルドする

アプリの JAR は、どのベースイメージでも同じものを使います。ベースイメージだけを替えて、イメージを作ります。

### 3-1. Dockerfile を書き換える

`app/Dockerfile` をエディターで開きます。実行ステージのベースイメージを、ビルド時に指定できるように、次の 2 か所を書き換えます。

**(1) ファイルの先頭に、`ARG` 命令を追記する**

最初の `FROM`(`FROM maven:... AS build`)の**前**に、次の 2 行(コメントと `ARG`)を**追記**します。既存の行は変えません。

```dockerfile
# 追記する内容
# 実行ステージのベースイメージ(既定値)。docker build --build-arg BASE_IMAGE=... で上書きできる
ARG BASE_IMAGE=eclipse-temurin:21.0.13_9-jre
```

**(2) 実行ステージの `FROM` を書き換える**

2 つ目の `FROM`(実行ステージ)の行を**上書き**します。1 つ目の `FROM`(`FROM maven:... AS build`)は変えません。

```dockerfile
# 変更前
FROM eclipse-temurin:21.0.13_9-jre

# 変更後
FROM ${BASE_IMAGE}
```

書き換えた後の `app/Dockerfile` は次のようになります。

```dockerfile
# モジュール4 の出発点: モジュール3 の完成形(マルチステージビルド)

# 実行ステージのベースイメージ(既定値)。docker build --build-arg BASE_IMAGE=... で上書きできる
ARG BASE_IMAGE=eclipse-temurin:21.0.13_9-jre

# ---- ビルドステージ: JDK と Maven で JAR を作る ----
FROM maven:3.9.16-eclipse-temurin-21 AS build

WORKDIR /app

# 依存関係の定義を先にコピーし、依存ライブラリを取得する
COPY pom.xml .
RUN mvn -B dependency:go-offline

# ソースコードをコピーしてビルドする
COPY src ./src
RUN mvn -B package -DskipTests

# ---- 実行ステージ: JRE だけのイメージに JAR をコピーする ----
FROM ${BASE_IMAGE}

WORKDIR /app

# ビルドステージで作った JAR だけをコピーする(ソースや Maven は含まれない)
COPY --from=build /app/target/app.jar app.jar

ENV APP_TITLE="ToDo App (Docker)"

EXPOSE 8081

CMD ["java", "-jar", "app.jar"]
```

| 命令 | 役割 |
|---|---|
| `ARG BASE_IMAGE=...` | ビルド時に指定できる変数を宣言する。`=` の後ろは、指定がないときの既定値 |
| `FROM ${BASE_IMAGE}` | 変数の値を、ベースイメージの名前として使う |
| `docker build --build-arg BASE_IMAGE=...` | ビルド時に、変数の値を指定する |

> [!WARNING]
> `FROM` で使う `ARG` は、最初の `FROM` よりも**前**に書く必要があります。

完成形は `solution/Dockerfile` です。

### 3-2. JDK、JRE(Ubuntu)、JRE(Alpine)でビルドする

`--build-arg` でベースイメージを指定して、3 つのイメージを作ります。ビルドステージは、モジュール 3 のキャッシュが使われるため、速く終わります。

```bash
docker build -t todo-app:ubuntu-jdk --build-arg BASE_IMAGE=eclipse-temurin:21.0.13_9-jdk .
docker build -t todo-app:ubuntu-jre --build-arg BASE_IMAGE=eclipse-temurin:21.0.13_9-jre .
docker build -t todo-app:alpine-jre --build-arg BASE_IMAGE=eclipse-temurin:21.0.13_9-jre-alpine .
```

> [!NOTE]
> `Alpine Linux` は、サイズが小さい軽量な Linux です。Ubuntu とは、基本の C ライブラリ(glibc と musl)など、中身が違います。この違いによる互換性の問題は、スライドで説明します。このアプリは、Java の部分だけで動くため、どちらのイメージでも動きます。

### 3-3. distroless でビルドする

distroless は、アプリの実行に必要なものだけを含み、シェルやパッケージ管理ツールを含まないイメージです。distroless は、ENTRYPOINT などの作りが違うため、専用の Dockerfile を使います。

`solution/` から、`Dockerfile.distroless` を `app/` にコピーします。

```bash
# Linux / macOS
cp ../solution/Dockerfile.distroless .
```

```powershell
# Windows (PowerShell)
Copy-Item ..\solution\Dockerfile.distroless .
```

`Dockerfile.distroless` を開き、これまでの Dockerfile との違いを確認します。

| 違い | 内容 |
|---|---|
| `FROM gcr.io/distroless/java21-debian13` | 実行ステージのベースイメージ。`gcr.io` は、Google のコンテナレジストリ |
| `CMD ["/app/app.jar"]` | distroless の Java イメージは、ENTRYPOINT が `java -jar` に設定済みのため、CMD には JAR のパスだけを書く |

ビルドします。`-f` で、使う Dockerfile を指定します。

```bash
docker build -f Dockerfile.distroless -t todo-app:distroless .
```

## 手順 4: ベースイメージを比べる

### 4-1. イメージのサイズを比べる

```bash
docker image ls todo-app
```

`SIZE` の列を、計測記録シートの「イメージサイズ」に記録します。`todo-app:v1` と `todo-app:v4` も一緒に表示されるので、比べます。

| 比べるもの | 確かめること |
|---|---|
| `ubuntu-jdk` と `ubuntu-jre` | JDK を JRE に替えるだけで、どれだけ小さくなるか |
| `ubuntu-jre` と `alpine-jre` | ベースの OS を替えると、どれだけ小さくなるか |
| `ubuntu-jre` と `distroless` | シェルなどを含まないと、どれだけ小さくなるか |
| `v1` と、一番小さいイメージ | モジュール 2 の素朴な Dockerfile から、どれだけ小さくなったか |

### 4-2. 起動時間を比べる

4 つのイメージから、コンテナを起動します。ホスト側のポートは、イメージごとに別のものにします。

```bash
docker run -d --name todo-ubuntu-jdk -p 8081:8081 todo-app:ubuntu-jdk
docker run -d --name todo-ubuntu-jre -p 8082:8081 todo-app:ubuntu-jre
docker run -d --name todo-alpine-jre -p 8083:8081 todo-app:alpine-jre
docker run -d --name todo-distroless -p 8084:8081 todo-app:distroless
```

アプリの起動が終わるまで、二十秒ほど待ちます。そのあと、起動にかかった時間を、ログから確認します。

```bash
# Linux / macOS
for n in ubuntu-jdk ubuntu-jre alpine-jre distroless; do echo "== $n"; docker logs todo-$n 2>&1 | grep Started; done
```

```powershell
# Windows (PowerShell)
foreach ($n in "ubuntu-jdk","ubuntu-jre","alpine-jre","distroless") { "== $n"; docker logs "todo-$n" 2>&1 | Select-String Started }
```

`Started TodoApplication in 5.123 seconds` のような行が表示されます。この秒数を、計測記録シートの「起動時間」に記録します。

> [!NOTE]
> 4 つを同時に起動したため、1 つだけ起動したときより、時間が長くなります。順位を比べるものではなく、大きな差があるかどうかを見るための値です。Java アプリの起動時間は、ベースイメージの違いより、アプリ自体の初期化に使われる時間が大部分を占めます。

ブラウザーでも確認します。`http://localhost:8084/` (code-server 環境では `/proxy/8084/`)を開き、distroless のコンテナで、ToDo アプリが動いていることを確認します。

### 4-3. イメージに入っているツールを比べる

コンテナの中でコマンドを実行して、入っているツールを確認します。`docker exec` は、動いているコンテナの中で、コマンドを実行します。

まず、JDK のイメージで、`javac`(Java のコンパイラ)、`curl`、`wget` があるかを確認します。

```bash
docker exec todo-ubuntu-jdk sh -c "which javac curl wget"
```

JRE(Ubuntu)のイメージも確認します。

```bash
docker exec todo-ubuntu-jre sh -c "which javac curl wget"
```

JDK のイメージにだけ `javac` があり、JRE のイメージにはありません。

Alpine のイメージも確認します。

```bash
docker exec todo-alpine-jre sh -c "which javac curl wget"
```

Ubuntu のイメージとは、表示されるコマンドが違うことを確認します。

最後に、distroless のイメージで、同じコマンドを実行します。

```bash
docker exec todo-distroless sh -c "which javac curl wget"
```

次のようなエラーになります。

```
OCI runtime exec failed: exec failed: unable to start container process: exec: "sh": executable file not found in $PATH: unknown
```

distroless のイメージには、シェル(`sh`)自体が入っていません。コンテナの中に入って調べることも、`curl` などでアプリの動作を確かめることもできません。

| | ubuntu-jdk | ubuntu-jre | alpine-jre | distroless |
|---|---|---|---|---|
| `sh` でコンテナの中に入れる | 入れる | 入れる | 入れる | 入れない |
| `javac` | あり | なし | なし | (確認できない) |
| `curl` / `wget` | 確認する | 確認する | 確認する | なし |

実際の結果を、計測記録シートの「`sh` でコンテナの中に入れるか」と「`javac`、`curl`、`wget` の有無」に記録します。

> [!NOTE]
> シェルがないことは、デバッグのしにくさにつながる一方で、攻撃者がコンテナに侵入したときに使える道具が少ない、という利点でもあります。distroless には、デバッグ用にシェルを含む `debug` タグのイメージもあります。

### 4-4. コンテナを削除する

```bash
docker rm -f todo-ubuntu-jdk todo-ubuntu-jre todo-alpine-jre todo-distroless
```

## 手順 5: 結果を比べて、ベースイメージを選ぶ

計測記録シートを見ながら、それぞれのイメージの特徴を整理します。

| ベースイメージ | 特徴 | 向いている場面 |
|---|---|---|
| Ubuntu の JDK | 大きい。コンパイラなど、開発用の道具が入っている | ビルドステージ。開発中の動作確認 |
| Ubuntu の JRE | サイズは中程度。シェルや `curl` が使え、扱いやすい | 標準的な選択。デバッグしやすさを重視する場合 |
| Alpine の JRE | 小さい。シェルが使える | サイズを小さくしたい場合。ただし、ライブラリの互換性に注意が必要 |
| distroless | 小さい。シェルがない | 攻撃者がコンテナの中で使える道具を、減らしたい場合。デバッグの方法を別に用意する必要がある |

イメージのサイズが小さいほど、よいとは限りません。サイズ、デバッグのしやすさ、ライブラリの互換性、安全性のバランスで選びます。

なお、パッケージの数が少ないことと、既知の脆弱性の件数が少ないことは、同じではありません。この点は、スライドで説明します。脆弱性のスキャンは、モジュール 5 で、Trivy を使って行います。
`scratch`(何も含まない空のイメージ)や、`slim`(Debian の軽量版)など、ほかのベースイメージの種類は、スライドで説明します。

## 手順 6: 後片付け

手順 2-2 で作ったイメージと、サイズが大きい JDK のイメージを削除します。

```bash
docker image rm layer-demo:bad layer-demo:good todo-app:ubuntu-jdk
```

`todo-app:ubuntu-jre` は、モジュール 5 で使うため、削除せずに残しておきます。`todo-app:v1` と `todo-app:v4` は、このあとのハンズオンでは使いません。`todo-app:alpine-jre` と `todo-app:distroless` も、使いません。ディスクの容量が足りない場合は、削除して構いません。

```bash
docker image ls todo-app
```

`TAG` が `ubuntu-jre` の行があれば問題ありません。モジュール 5 は、このイメージから始めます。

`app/` にコピーした `Dockerfile.distroless` は、そのまま残して構いません。

## まとめ

| 学んだこと | 内容 |
|---|---|
| イメージのサイズの調べ方 | `docker history` でレイヤーごとのサイズを見る |
| レイヤーの性質 | 削除しても、元のレイヤーのサイズは減らない。作る処理と削除する処理は、同じ `RUN` にまとめる |
| ベースイメージの切り替え | `ARG` と `--build-arg` で、ベースイメージだけを替えて、同じアプリをビルドできる |
| ベースイメージの違い | サイズ、入っているツール(シェルなど)が違う。起動時間には大きな差が出にくい |
| ベースイメージの選び方 | サイズだけでなく、デバッグのしやすさ、互換性、安全性のバランスで選ぶ |

## トラブルシューティング

| 症状 | 対処 |
|---|---|
| `docker pull gcr.io/distroless/java21-debian13` に失敗する | ネットワークの制限で、`gcr.io` に接続できない可能性があります。講師に連絡してください。distroless 以外の手順は、そのまま進められます |
| `docker build` で `invalid reference format` のようなエラーになる | `ARG BASE_IMAGE=...` の行が、最初の `FROM` よりも後ろにあります。最初の `FROM` よりも前に移動します |
| 手順 4-2 の `docker run` で `port is already allocated` | 同じポートを使うコンテナが残っています。`docker ps -a` で確認し、`docker rm -f` で削除します |
| 手順 4-2 の `docker logs` に `Started` が出ない | アプリの起動が終わっていません。さらに十秒ほど待って、もう一度実行します |
| `docker build -f Dockerfile.distroless` で `Dockerfile.distroless: no such file` | `app/` に `Dockerfile.distroless` をコピーしたか確認します(手順 3-3) |
