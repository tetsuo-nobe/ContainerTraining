# ハンズオン 5: セキュアなイメージビルド

## 目的

コンテナは、アプリを隔離して動かす仕組みですが、設定によっては、侵入されたときの被害が大きくなります。
このハンズオンでは、次の 3 つを実習して、より安全なイメージを作ります。

1. **実行時の権限を絞る**: 非 root のユーザーで実行し、ファイルシステムを読み取り専用にする
2. **シークレットをイメージに含めない**: パスワードがイメージに残ってしまう危険性を確認し、実行時に渡す
3. **脆弱性をスキャンする**: Trivy でイメージをスキャンして、結果を読み、ベースイメージの更新で対処する

## 所要時間

約 40 分(手順 4-3 のオプションを除く)

## 前提

- モジュール 4 を終えていて、`todo-app:ubuntu-jre` のイメージが残っていること
- Docker が使えること(トレーニングの開発環境の code-server、Docker Desktop、または Docker Engine)
- Trivy が使えること。次のコマンドで確認します。トレーニングの開発環境の code-server には入っています。自分の PC で実施する場合は、Trivy を、バージョンを固定してインストールしてください(`latest` は使いません)

```bash
trivy --version
```

- `curl` が使えること(Windows の PowerShell では `curl.exe` と入力します)
- ブラウザーでアプリを開く方法は、モジュール 2 の「ブラウザーでアプリを開く方法」を参照してください。code-server 環境では `https://<code-server のドメイン>/proxy/<ポート>/` を使います

## フォルダ構成

```
module5/
├── README.md        このファイル
├── secret-demo/     手順 3 で使う、シークレットの扱いを確かめるための Dockerfile
│   ├── Dockerfile.env
│   └── Dockerfile.arg
├── app/             ハンズオンで使うアプリ(モジュール 4 の完成形と同じ内容)
└── solution/        完成形(答え合わせ用)
    └── Dockerfile   非 root のユーザーで実行する Dockerfile(手順 2-2)
```

## このハンズオンで作るイメージ

| タグ | 内容 | 手順 |
|---|---|---|
| `todo-app:nonroot` | 非 root のユーザーで実行するイメージ | 手順 2-2 |
| `secret-demo:env` | シークレットを `ENV` で設定した、悪い例 | 手順 3-1 |
| `secret-demo:arg` | シークレットをビルド引数で渡した、悪い例 | 手順 3-1 |
| `todo-app:old-base` | 古いベースイメージで作ったイメージ(スキャン用) | 手順 4-2 |
| `todo-app:pinned` | ダイジェストで固定したベースイメージで作ったイメージ(オプション) | 手順 4-3 |

## 計測記録シート

Excel ファイル(`handson-record-sheet.xlsx`)の「モジュール5」シートに記録します。次の表は、そのシートと同じ項目です。Trivy の結果の `Total:` の行にある、OS のパッケージの件数を記録します。

| 計測項目 | ubuntu-jre | old-base |
|---|---|---|
| CRITICAL の件数 | | |
| HIGH の件数 | | |

---

## 手順 1: 準備

`cd module5/app` のように、フォルダを移動するコマンドは、**リポジトリのルート(`ContainerTraining` フォルダ)を基準**にしています。まず、今いるフォルダを確認します。

```bash
pwd
```

表示されたパスが `ContainerTraining` で終わっていれば、リポジトリのルートにいます。モジュール 4 の続きで、`.../ContainerTraining/module4/app` にいる場合は、リポジトリのルートまで戻ります。

```bash
cd ../..
```

リポジトリのルートから、`module5/app` ディレクトリに移動します。以降のコマンドは、特に断りがなければ `app/` で実行します。

```bash
cd module5/app
```

モジュール 4 で作ったイメージが残っていることを確認します。

```bash
docker image ls todo-app
```

`TAG` が `ubuntu-jre` の行があれば問題ありません。ない場合は、モジュール 4 に戻って、`todo-app:ubuntu-jre` を作ってください。

手順 4-2 で使う、古いベースイメージを、先にダウンロードしておきます。

```bash
docker pull eclipse-temurin:21.0.1_12-jre
```

## 手順 2: 実行時の権限を絞る

### 2-1. コンテナが root で動いていることを確認する

モジュール 4 で作った `todo-app:ubuntu-jre` を起動し、どのユーザーで動いているかを確認します。

```bash
docker run -d --name todo-root -p 8081:8081 todo-app:ubuntu-jre
```

```bash
docker exec todo-root whoami
docker exec todo-root id
```

`root` と、`uid=0(root)` が表示されます。Dockerfile に `USER` 命令を書いていないと、コンテナは root で動きます。

root で動いていると、コンテナの中で、アプリのファイルを自由に書き換えられます。確かめます。

```bash
docker exec todo-root touch /app/hacked
docker exec todo-root ls /app
```

`hacked` というファイルが作られています。アプリに脆弱性があり、攻撃者がコンテナの中でコマンドを実行できた場合、root なら、アプリのファイルを書き換えたり、ツールをインストールしたりできてしまいます。

コンテナを削除します。

```bash
docker rm -f todo-root
```

### 2-2. Dockerfile を書き換えて、非 root のユーザーで実行する

`app/Dockerfile` をエディターで開きます。実行ステージ(2 つ目の `FROM ${BASE_IMAGE}` 以降)を、次の 2 か所書き換えます。

**(1) ユーザーを作る `RUN` 命令を追記する**

実行ステージの `WORKDIR /app` の行の**下**に、次の `RUN` 命令を**追記**します。`Dockerfile` には `WORKDIR /app` が 2 つあります。追記するのは、`FROM ${BASE_IMAGE}` の行の、次にある `WORKDIR /app` です(1 つ目は、ビルドステージの `WORKDIR /app` です)。既存の行は変えません。

```dockerfile
# 追記する内容
# 非 root のユーザー(app)とグループを作る
# ログインできないユーザー(シェルは nologin)で、ホームディレクトリも作らない
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app
```

**(2) `USER` 命令を追記する**

`EXPOSE 8081` の行の**下**に、次の `USER` 命令を**追記**します。`CMD [...]` の行は、`USER` 命令の下に残ります。

```dockerfile
# 追記する内容
# これ以降の命令と、コンテナの実行は、非 root のユーザー(app)で行う
USER app
```

書き換えた後の実行ステージは、次のようになります。

```dockerfile
# ---- 実行ステージ: ビルド引数で指定されたベースイメージに JAR をコピーする ----
FROM ${BASE_IMAGE}

WORKDIR /app

# 非 root のユーザー(app)とグループを作る
# ログインできないユーザー(シェルは nologin)で、ホームディレクトリも作らない
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app

# ビルドステージで作った JAR だけをコピーする(ソースや Maven は含まれない)
COPY --from=build /app/target/app.jar app.jar

ENV APP_TITLE="ToDo App (Docker)"

EXPOSE 8081

# これ以降の命令と、コンテナの実行は、非 root のユーザー(app)で行う
USER app

CMD ["java", "-jar", "app.jar"]
```

| 命令 | 役割 |
|---|---|
| `RUN groupadd ... && useradd ...` | root のユーザーで、`app` というユーザーとグループを作る。ユーザー ID は 10001 |
| `USER app` | これ以降の命令と、コンテナの実行に使うユーザーを、`app` にする |

> [!WARNING]
> `USER` は、ユーザーを作った**後**に書きます。`USER` より前の命令(ユーザーの作成など)は、root で実行されます。

> [!NOTE]
> この手順の `groupadd` と `useradd` は、Ubuntu ベースのイメージ用のコマンドです。Alpine ベースのイメージでは、`addgroup -S` と `adduser -S` を使います。

完成形は `solution/Dockerfile` です。

### 2-3. 非 root で動くことを確認する

ビルドして、起動します。

```bash
docker build -t todo-app:nonroot .
docker run -d --name todo-nonroot -p 8081:8081 todo-app:nonroot
```

どのユーザーで動いているかを確認します。

```bash
docker exec todo-nonroot whoami
docker exec todo-nonroot id
```

`app` と、`uid=10001(app) gid=10001(app)` が表示されます。

2-1 で成功した、アプリのフォルダへの書き込みを、もう一度試します。

```bash
docker exec todo-nonroot touch /app/hacked
```

`Permission denied`(権限がない)というエラーになります。非 root のユーザーは、アプリのファイルを書き換えられません。

アプリが動くことも確認します。起動に十数秒かかるため、待ってから実行します。

```bash
curl http://localhost:8081/api/info
```

コンテナを削除します。

```bash
docker rm -f todo-nonroot
```

### 2-4. ファイルシステムを読み取り専用にする

`docker run --read-only` を付けると、コンテナのファイルシステムが読み取り専用になります。アプリが書き換えられるファイルが減り、攻撃者がファイルを置いたり、書き換えたりしにくくなります。

まず、読み取り専用にすると、どうなるかを確認します。root のイメージで、ファイルを作ってみます。

```bash
docker run --rm --read-only todo-app:ubuntu-jre touch /app/x
```

`Read-only file system`(読み取り専用のファイルシステム)というエラーになります。

次に、アプリを読み取り専用で起動します。

```bash
docker run -d --name todo-ro --read-only -p 8081:8081 todo-app:nonroot
```

数秒待ってから、コンテナの状態を確認します。

```bash
docker ps -a
```

`STATUS` が `Exited` になっています。ログを確認します。

```bash
docker logs todo-ro
```

一時ディレクトリを作れない、という内容のエラー(例: `Unable to create tempDir`)が出ています。アプリ(Tomcat)は、起動時に `/tmp` に一時ファイルを作るためです。

コンテナを削除し、`/tmp` だけを書き込み可能にして起動し直します。`--tmpfs /tmp` は、メモリ上の書き込み可能な領域を、`/tmp` に割り当てます。

```bash
docker rm -f todo-ro
docker run -d --name todo-ro --read-only --tmpfs /tmp -p 8081:8081 todo-app:nonroot
```

起動に十数秒かかるため、待ってから、アプリが動くことと、読み取り専用になっていることを確認します。

```bash
curl http://localhost:8081/api/info
docker inspect --format '{{.HostConfig.ReadonlyRootfs}}' todo-ro
```

`true` と表示されれば、読み取り専用で動いています。

コンテナを削除します。

```bash
docker rm -f todo-ro
```

> [!NOTE]
> 実際の運用では、非 root のユーザーと、読み取り専用のファイルシステムを組み合わせます。アプリが書き込む場所(`/tmp` など)だけを、書き込み可能にします。
> そのほかの権限を絞る方法(`--cap-drop ALL` で不要な権限を外す、`--security-opt no-new-privileges` で権限の昇格を防ぐ、など)は、スライドで説明します。

## 手順 3: シークレットをイメージに含めない

パスワードや API トークンのような、秘密にすべき値(シークレット)を、イメージに含めてはいけません。イメージは、レジストリに置かれたり、他の人に渡されたりするため、イメージの中のシークレットは、読み取られる可能性があります。
`secret-demo/` には、シークレットを含めてしまう悪い例の Dockerfile があります。値は、練習用のダミー(`dummy-password-12345`)です。

### 3-1. イメージに残るシークレットを確認する

`secret-demo/` ディレクトリに移動します。

```bash
cd ../secret-demo
```

2 つの Dockerfile の違いを確認します。

| ファイル | シークレットの渡し方 |
|---|---|
| `Dockerfile.env` | `ENV DB_PASSWORD=...` で、Dockerfile に直接書く |
| `Dockerfile.arg` | `ARG DB_PASSWORD` で、`docker build --build-arg` から渡す |

どちらもビルドします。

```bash
docker build -f Dockerfile.env -t secret-demo:env .
docker build -f Dockerfile.arg -t secret-demo:arg --build-arg DB_PASSWORD=dummy-password-12345 .
```

**`ENV` で設定した場合**

イメージの設定を確認します。

```bash
docker image inspect secret-demo:env --format '{{.Config.Env}}'
```

`DB_PASSWORD=dummy-password-12345` が表示されます。このイメージを持っている人は、誰でも読めます。

**ビルド引数(`ARG`)で渡した場合**

イメージの履歴を確認します。

```bash
# Linux / macOS
docker history --no-trunc secret-demo:arg | grep DB_PASSWORD
```

```powershell
# Windows (PowerShell)
docker history --no-trunc secret-demo:arg | Select-String DB_PASSWORD
```

`DB_PASSWORD=dummy-password-12345` を含む行が表示されます。`docker build --build-arg` で渡しただけで、イメージの中に残らないように見えますが、履歴に残ります。

> [!WARNING]
> モジュール 4 で確認したとおり、イメージはレイヤーを積み重ねたもので、あとのレイヤーでファイルを削除しても、元のレイヤーに残ります。シークレットを `COPY` してから削除する書き方も、安全ではありません。

### 3-2. シークレットを実行時に渡す

イメージにシークレットを含めずに、**コンテナを起動するときに**渡します。環境変数で渡す場合は、`docker run -e` を使います。

```bash
docker run --rm -e DB_PASSWORD=dummy-password-12345 todo-app:ubuntu-jre env
```

コンテナの中の環境変数の一覧が表示され、`DB_PASSWORD=dummy-password-12345` があります。アプリは、この環境変数を読んで使えます。

一方、イメージには、シークレットが含まれていません。確認します。

```bash
docker image inspect todo-app:ubuntu-jre --format '{{.Config.Env}}'
```

```bash
# Linux / macOS
docker history --no-trunc todo-app:ubuntu-jre | grep DB_PASSWORD
```

```powershell
# Windows (PowerShell)
docker history --no-trunc todo-app:ubuntu-jre | Select-String DB_PASSWORD
```

1 つ目のコマンドの結果に `DB_PASSWORD` はありません。2 つ目のコマンドは、何も表示しません。

> [!CAUTION]
> 環境変数で渡したシークレットも、`docker inspect` でコンテナの設定を見ると読めてしまいます。より安全にするには、シークレットをファイルにして、読み取り専用でコンテナに渡す方法があります(例: `docker run -v ./db_password.txt:/run/secrets/db_password:ro ...`)。本番では、シークレットを管理する専用のサービスを使うのが一般的です。これらは、スライドで説明します。

`app/` ディレクトリに戻ります。

```bash
cd ../app
```

---

> [!IMPORTANT]
> **参考トピック(ハンズオンでは実施しません)**
>
> **この枠から、「参考トピックはここまでです」と書かれた枠までは、ハンズオンの手順ではありません。**
> ビルドの途中で必要になるシークレットを、安全に渡す方法を紹介する読み物です。コマンドを実行する必要はありません。講師の説明を聞きながら、読み進めてください。

### 参考 1. ビルドシークレットで、ビルドの途中だけシークレットを使う

ビルドの途中で、シークレットが必要になることがあります(例: 社内のパッケージリポジトリから、トークンを使って、ライブラリをダウンロードする)。このときに、`ARG` や `ENV` を使うと、手順 3-1 のとおり、シークレットがイメージに残ります。

BuildKit の**ビルドシークレット**(`RUN --mount=type=secret`)を使うと、その `RUN` 命令の実行中だけ、シークレットをファイルとして渡せます。シークレットは、イメージのレイヤーにも、履歴にも残りません。

Dockerfile では、`RUN` に `--mount=type=secret` を付けて、渡されたファイルを読みます。

```dockerfile
# シークレットは /run/secrets/api_token というファイルとして、この RUN の間だけ見える
RUN --mount=type=secret,id=api_token \
    curl -H "Authorization: Bearer $(cat /run/secrets/api_token)" https://example.com/package.tar.gz -o package.tar.gz
```

ビルドするときに、`--secret` で、シークレットを渡します。

```bash
docker build --secret id=api_token,src=./api_token.txt -t myapp .
```

注意点は、次のとおりです。

- BuildKit が必要です。
- シークレットを書いたファイル(この例では `api_token.txt`)は、Git にコミットしたり、ビルドコンテキストに含めたりしないようにします。

> [!NOTE]
> **参考トピックはここまでです。** 次の手順 4 から、ハンズオンに戻ります。

---

## 手順 4: Trivy で脆弱性をスキャンする

Trivy は、イメージに含まれるパッケージやライブラリに、既知の脆弱性がないかを調べるツールです。調べた結果は、日々変わります。新しい脆弱性が見つかったり、修正版が出たりするためです。手順書に書いた件数は目安で、実際の件数と違うことがあります。

### 4-1. スキャンして、結果を読む

モジュール 4 で作った `todo-app:ubuntu-jre` をスキャンします。重大度が高いものだけを表示します。

```bash
trivy image --scanners vuln --pkg-types os --severity HIGH,CRITICAL todo-app:ubuntu-jre
```

`--pkg-types os` は、スキャンの対象を、**OS のパッケージ**に絞る指定です。この手順では、ベースイメージの違いを比べるため、OS のパッケージだけをスキャンします。アプリの JAR に含まれるライブラリ(Spring Boot など)は、スキャンしません。JAR のライブラリをスキャンするには、約 1 GB の Java 用データベースが必要で、ダウンロードに時間と容量がかかるためです。ライブラリのスキャンは、スライドで説明します。

初回は、脆弱性のデータベースの更新に、少し時間がかかることがあります。

次のような出力になります(一部を省略しています。件数や脆弱性の ID は、日によって変わります)。

```
2026-12-27T06:40:09Z    INFO    Detected OS     family="ubuntu" version="26.04"
2026-12-27T06:40:09Z    INFO    [ubuntu] Detecting vulnerabilities...   os_version="26.04" pkg_num=140

Report Summary

┌────────────────────────────────────┬────────┬─────────────────┐
│               Target               │  Type  │ Vulnerabilities │
├────────────────────────────────────┼────────┼─────────────────┤
│ todo-app:ubuntu-jre (ubuntu 26.04) │ ubuntu │        6        │
└────────────────────────────────────┴────────┴─────────────────┘

todo-app:ubuntu-jre (ubuntu 26.04)

Total: 6 (HIGH: 6, CRITICAL: 0)

┌──────────┬─────────────────┬──────────┬────────┬───────────────────┬─────────────────┬─────────────────────────────────────┐
│ Library  │  Vulnerability  │ Severity │ Status │ Installed Version │  Fixed Version  │                Title                │
├──────────┼─────────────────┼──────────┼────────┼───────────────────┼─────────────────┼─────────────────────────────────────┤
│ libc-bin │ CVE-2026-136270 │ HIGH     │ fixed  │ 2.43-2ubuntu2.4   │ 2.43-2ubuntu2.8 │ glibc: Privilege escalation in ...  │
│ ...      │                 │          │        │                   │                 │                                     │
└──────────┴─────────────────┴──────────┴────────┴───────────────────┴─────────────────┴─────────────────────────────────────┘
```

> [!NOTE]
> `Detected OS` の行で、イメージの OS の種類とバージョンが分かります。`todo-app:ubuntu-jre` は、`eclipse-temurin:21.0.13_9-jre` をベースにしていて、このタグの OS は Ubuntu 26.04 です(ベースイメージの提供元が、タグの OS を変えることがあります)。

出力は、次の 2 つの部分に分かれています。

- **`Report Summary`**: スキャンの対象ごとの、脆弱性の件数をまとめた表です。
- **スキャンの対象ごとの詳細**: 対象の名前、`Total:` の行、脆弱性の一覧の表です。

| 表の見出し(例) | 内容 |
|---|---|
| `Report Summary` の表 | スキャンの対象(`Target`)、種類(`Type`)、脆弱性の件数(`Vulnerabilities`)。件数が 0 の対象は `0`(問題なし)と表示される |
| 対象を示す行(例: `todo-app:ubuntu-jre (ubuntu 26.04)`) | 詳細の表の対象。この手順では、OS のパッケージだけがスキャンされる |
| `Total: N (HIGH: x, CRITICAL: y)` | 重大度が HIGH と CRITICAL の脆弱性の、合計の件数 |
| `Library` | 脆弱性が見つかったパッケージの名前。同じ脆弱性が、複数のパッケージで見つかった場合は、1 つの脆弱性の行に、複数のパッケージがまとめて表示される |
| `Vulnerability` | 脆弱性の ID(`CVE-` で始まる番号) |
| `Severity` | 重大度。`CRITICAL`(致命的)、`HIGH`(高)、`MEDIUM`(中)、`LOW`(低) |
| `Status` | 修正の状況。`fixed`(修正版がある)、`affected`(修正版がまだない)など |
| `Installed Version` | イメージに入っている、パッケージのバージョン |
| `Fixed Version` | 修正されたバージョン。`Status` が `fixed` のときに表示される |

読み方のポイントは、次のとおりです。

- まず、`Total:` の行で、件数を確認します。この件数を、計測記録シートの「ubuntu-jre」の列に、「HIGH の件数」と「CRITICAL の件数」として記録します。`Total: 6 (HIGH: 6, CRITICAL: 0)` なら、HIGH は 6、CRITICAL は 0 です。
- `Status` が `fixed` で、`Fixed Version` があるものは、パッケージを更新すれば直ります。
- `Status` が `affected` のものは、修正版がまだありません。ベースイメージの提供元が、修正版を出すのを待ちます。
- 件数が 0 でない場合でも、すぐに使えないわけではありません。重大度、修正版の有無、その脆弱性がアプリから使われるかを見て、対処を決めます。

修正版があるものだけを表示することもできます。

```bash
trivy image --scanners vuln --pkg-types os --severity HIGH,CRITICAL --ignore-unfixed todo-app:ubuntu-jre
```

### 4-2. 古いベースイメージを更新して、脆弱性を減らす

古いバージョンのベースイメージを使うと、どうなるかを確認します。手順 1 でダウンロードした、`eclipse-temurin:21.0.1_12-jre`(2024 年 1 月のイメージ)で、アプリのイメージを作ります。

```bash
docker build -t todo-app:old-base --build-arg BASE_IMAGE=eclipse-temurin:21.0.1_12-jre .
```

スキャンして、`Total:` の行を確認します。

```bash
# Linux / macOS
trivy image --scanners vuln --pkg-types os --severity HIGH,CRITICAL todo-app:old-base | grep Total
```

```powershell
# Windows (PowerShell)
trivy image --scanners vuln --pkg-types os --severity HIGH,CRITICAL todo-app:old-base | Select-String Total
```

OS のパッケージの件数を、計測記録シートの「old-base」の列に記録します。手順 4-1 で記録した `ubuntu-jre`(最新のベースイメージ、`21.0.13_9-jre`)と比べて、`old-base` のほうが、件数が多いことを確認します。どちらも Ubuntu で、脆弱性の情報の元と、重大度の付け方が同じため、公平に比べられます。

修正版がある脆弱性だけを表示して、`Fixed Version` を確認します。

```bash
trivy image --scanners vuln --pkg-types os --severity HIGH,CRITICAL --ignore-unfixed todo-app:old-base
```

表示された脆弱性は、パッケージを更新すれば直るものです。ベースイメージを、新しいバージョンに替えて、イメージを作り直すと、まとめて直ります。`todo-app:ubuntu-jre` は、新しいバージョンのベースイメージで作ったイメージです。

> [!TIP]
> 脆弱性への対処の基本は、次のとおりです。
> - ベースイメージを、定期的に新しいバージョンに更新して、イメージを作り直す。
> - 使わないパッケージを含めない(軽いベースイメージを選ぶ、マルチステージビルドを使う)。管理や対処の対象が減ります。ただし、パッケージが少ないイメージの脆弱性の件数が、必ず少なくなるわけではありません(件数は、OS の脆弱性情報や、重大度の付け方でも変わります)。
> - ビルドのたびに、スキャンして、結果を確認する。

### 4-3. 【オプション】タグではなく、ダイジェストでベースイメージを固定する

> [!NOTE]
> **この手順は、オプションです。時間がある場合に実施します。**

`eclipse-temurin:21.0.13_9-jre` のような**タグ**は、あとから別のイメージを指すように、付け替えられることがあります。同じタグでも、ビルドする日によって、中身が変わる可能性があります。
**ダイジェスト**(`sha256:...` で始まる文字列)は、イメージの中身から計算される値で、中身が変われば、値も変わります。ダイジェストで指定すると、いつビルドしても、同じ中身のベースイメージになります。

ベースイメージのダイジェストを調べます。

```bash
docker inspect --format '{{index .RepoDigests 0}}' eclipse-temurin:21.0.13_9-jre
```

`eclipse-temurin@sha256:...` という形の文字列が表示されます。これを、ベースイメージの指定にします。`docker build` の `--build-arg` で、タグの後ろに `@` とダイジェストを付けて、渡します。Dockerfile は、書き換えません。

```bash
docker build -t todo-app:pinned --build-arg BASE_IMAGE=eclipse-temurin:21.0.13_9-jre@sha256:<上で調べたダイジェスト> .
```

`<上で調べたダイジェスト>` は、先ほど表示された `sha256:` の後ろの文字列に置き換えます。

ビルドが成功し、イメージ `todo-app:pinned` ができます。今は、タグで作った `todo-app:ubuntu-jre` と、同じ中身のベースイメージを使っているため、見た目の違いは出ません。違いが出るのは、あとで、提供元がタグを別のイメージに付け替えたときです。

**ダイジェストが違うと、どうなるか**

ダイジェストで固定した指定が、実際に守られることを確認します。存在しない(間違った)ダイジェストを、指定してビルドします。ここでは、`0` を 64 個並べた値を使います。タグ(`21.0.13_9-jre`)は、本物のままです。

```bash
docker build -t todo-app:pinned-ng --build-arg BASE_IMAGE=eclipse-temurin:21.0.13_9-jre@sha256:0000000000000000000000000000000000000000000000000000000000000000 .
```

**期待される結果は、ビルドが失敗することです。** `not found`(見つからない)という内容のエラーが表示されます。例えば、次のような文面です(環境や Docker のバージョンで、違うことがあります)。

```
ERROR: failed to solve: eclipse-temurin@sha256:0000...0000: not found
```

タグは、存在する本物の `21.0.13_9-jre` なのに、ビルドが失敗しました。ダイジェストを一緒に指定すると、Docker は、タグを無視して、ダイジェストで指定された中身だけを使うためです。中身が一致するイメージがなければ、別のイメージで代用せずに、失敗します。

イメージができていないことを確認します。

```bash
docker image ls todo-app
```

`todo-app:pinned-ng` の行は、ありません。

> [!CAUTION]
> ダイジェストで固定すると、ベースイメージが自動では更新されなくなります。脆弱性が修正された新しいベースイメージを使うには、ダイジェストを更新する必要があります。固定と更新の運用は、スライドで説明します。

## 手順 5: 後片付け

このハンズオンで作ったイメージを削除します。

```bash
docker image rm secret-demo:env secret-demo:arg todo-app:nonroot todo-app:old-base
```

手順 4-3 を実施した場合は、`todo-app:pinned` も削除します。

```bash
docker image rm todo-app:pinned
```

コンテナが残っていないことを確認します。

```bash
docker ps -a
```

モジュール 6 は、別のアプリを使います。モジュール 2 から 4 で作った `todo-app` のイメージは、ディスクの容量が足りなくなった場合に、削除して構いません。

## まとめ

| 学んだこと | 内容 |
|---|---|
| 非 root での実行 | `USER` 命令で、非 root のユーザーに切り替える。アプリのファイルを書き換えられなくなる |
| 読み取り専用 | `--read-only` で、ファイルシステムを読み取り専用にする。アプリが書き込む場所だけ、`--tmpfs` などで書き込み可能にする |
| シークレット | `ENV` やビルド引数で渡すと、イメージに残る。実行時に渡す |
| ビルドシークレット | ビルドの途中で必要なシークレットは、`RUN --mount=type=secret` で渡す(参考トピック) |
| 脆弱性スキャン | Trivy で、イメージをスキャンする。件数、`Status`、`Fixed Version` を見る |
| 脆弱性への対処 | ベースイメージを更新する。使わないパッケージを含めない。ビルドのたびにスキャンする |
| ベースイメージの固定 | タグは付け替えられる。ダイジェストで固定すると、中身が変わらない |

## トラブルシューティング

| 症状 | 対処 |
|---|---|
| `trivy: command not found` | Trivy が入っていません。講師に連絡してください |
| Trivy の実行で、データベースのダウンロードに失敗する | ネットワークの制限で、データベースの取得元に接続できない可能性があります。講師に連絡してください |
| Trivy が `no space left on device` というエラーになる | `--pkg-types os` を付け忘れています。付けないと、約 1 GB の Java 用データベースを、メモリ上の `/tmp` にダウンロードしようとして、容量が足りなくなることがあります。コマンドに `--pkg-types os` を付けて、やり直します |
| Trivy が、イメージが見つからないというエラーになる | `docker image ls todo-app` で、スキャンするイメージがあることと、タグの綴りを確認します |
| 手順 2-3 の `docker build` で、`useradd: command not found` のようなエラーになる | Alpine ベースのイメージには、`useradd` がありません。`BASE_IMAGE` に、Ubuntu ベースのイメージを指定しているか確認します |
| 手順 2-4 の読み取り専用で、`/tmp` を書き込み可能にしてもコンテナが終了する | `docker logs todo-ro` で、書き込めない別の場所がないか確認します。`--tmpfs /tmp` の指定を確認します |
| `Conflict. The container name "/todo-root" is already in use` | 同じ名前のコンテナが残っています。`docker rm -f` で削除します |
| 手順 3-1 で、`docker history` に `DB_PASSWORD` が表示されない | Docker のバージョンによって、履歴の表示が違うことがあります。`docker image inspect secret-demo:arg` の結果も確認してください。講師に連絡してください |
| 手順 4-3 で `docker inspect` が、`RepoDigests` の値が空という意味のエラーになる | ベースイメージを、一度ダウンロードしている必要があります。`docker pull eclipse-temurin:21.0.13_9-jre` を実行してから、やり直します |
| 手順 4-3 で、間違ったダイジェストのビルドが成功してしまう | `@sha256:` の後ろが、0 を 64 個並べた値になっているか確認します。ダイジェストが正しい値だと、ビルドは成功します |
| `port is already allocated` | 前のコンテナが残っています。`docker ps -a` で確認し、`docker rm -f` で削除します |
