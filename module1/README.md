# ハンズオン 1: Webアプリケーションの準備

## 目的

以降の全セッションで使う Java の Web アプリケーション(ToDo アプリ)を用意し、ローカルで動かします。
そのうえで、12-Factor App の観点でコンテナ化に向かない箇所を見つけ、修正します。

このハンズオンでは Docker は使いません。

## 所要時間

約 45 分

## 前提

- JDK 21 がインストールされていること(`java -version` で確認)
- Git がインストールされていること(`git --version` で確認)
- Maven のインストールは不要です。同梱の Maven Wrapper(`mvnw` / `mvnw.cmd`)を使います
- `curl` が使えること(Windows の PowerShell では `curl.exe` と入力します)

## ブラウザーでアプリを開く方法

トレーニングの開発環境(EC2 上の code-server)では、コマンドは code-server のターミナルで実行します。`curl http://localhost:8081/...` のように、ターミナルからはそのまま `localhost` で接続できます。

ブラウザーからアプリを開くときは、`localhost` ではなく、code-server のポートプロキシを使います。code-server を開いている URL のパスを `/proxy/<ポート>/` に置き換えます。

| 手順書の表記 | ブラウザーで開く URL |
|---|---|
| `http://localhost:8081/` | `https://<code-server のドメイン>/proxy/8081/` |
| `http://localhost:9090/` | `https://<code-server のドメイン>/proxy/9090/` |

例えば code-server を `https://d1234abcd.cloudfront.net/?folder=/home/ec2-user/environment` で開いている場合、8081 番は `https://d1234abcd.cloudfront.net/proxy/8081/` で開けます。

> [!IMPORTANT]
> - URL の最後の `/` を省略しないでください。省略すると、画面は表示されても ToDo の一覧や追加が動きません。
> - code-server のパスワード認証を通るため、この URL は自分しか開けません。
> - code-server 自体が 8080 番を使っています。このため、アプリは 8081 番で起動します。
> - 自分の PC で実施する場合は、手順書どおり `http://localhost:8081/` を開きます。

## アプリケーションの概要

Spring Boot 3.5 で作った ToDo アプリです。Spring Boot には Apache Tomcat が組み込まれているため、Tomcat を別途インストールせずに `java -jar` で起動できます。

| 項目 | 内容 |
|---|---|
| フレームワーク | Spring Boot 3.5 (Spring MVC) |
| Web サーバー | 組み込み Apache Tomcat |
| ビルド | Maven (Maven Wrapper 同梱) |
| Java | 21 |
| 画面 | `http://localhost:8081/` (静的 HTML) |

API は次のとおりです。

| メソッド | パス | 内容 |
|---|---|---|
| GET | `/api/info` | タイトルとホスト名を返す |
| GET | `/api/todos` | ToDo の一覧を返す |
| POST | `/api/todos` | ToDo を追加する(`{"title":"..."}`) |
| PUT | `/api/todos/{id}/toggle` | 完了/未完了を切り替える |
| DELETE | `/api/todos/{id}` | ToDo を削除する |

## フォルダ構成

```
module1/
├── README.md      このファイル
├── app/           ハンズオンで使うアプリ(コンテナ化に不向きな箇所を含む)
└── solution/      修正済みのアプリ(答え合わせ用。モジュール2以降はこちらを使う)
```

---

## 手順 1: リポジトリを取得して、ビルドして起動する

### 1-1. リポジトリを取得する

ハンズオンで使うファイルは、GitHub のリポジトリにあります。ターミナルを開き、`git clone` でリポジトリを取得します。

code-server の環境では、メニューの「Terminal」から「New Terminal」を選ぶと、ターミナルが開きます。ターミナルは、作業用のフォルダ(`/home/ec2-user/environment`)で開きます。自分の PC で実施する場合は、作業用のフォルダを決めて、そのフォルダに移動してから実行します。

```bash
git clone https://github.com/tetsuo-nobe/ContainerTraining.git
```

取得が終わったら、リポジトリのフォルダ(`ContainerTraining`)に移動し、中身を確認します。

```bash
cd ContainerTraining
ls
```

`module1`、`module2` などのフォルダが表示されれば問題ありません。このコマンドは、Linux / macOS でも Windows (PowerShell) でも同じです。

> [!NOTE]
> 以降の手順の `cd module1/app` のように、フォルダを移動するコマンドは、このリポジトリのフォルダ(`ContainerTraining`)を基準にしています。別のフォルダにいるときは、先に `cd` でリポジトリのフォルダに戻ってください。

### 1-2. ビルドして起動する

`module1/app` ディレクトリに移動します。以降のコマンドは、特に断りがなければ `app/` で実行します。

```bash
cd module1/app
```

ビルドします(初回は依存ライブラリのダウンロードで数分かかります)。

```bash
# Linux / macOS
./mvnw clean package
```

```powershell
# Windows (PowerShell)
.\mvnw.cmd clean package
```

`target/app.jar` ができたら起動します。

```bash
java -jar target/app.jar
```

ログ出力が止まったらブラウザーで `http://localhost:8081/` (code-server 環境では `https://<code-server のドメイン>/proxy/8081/`)を開き、ToDo の追加、完了の切り替え、削除ができることを確認します。


> [!NOTE] code-server を使用している場合、右下に表示される [Open in Browser] ボタンからブラウザーで開くこともできます。

![alt text](images/image.png)


ターミナルから API を呼ぶこともできます。
起動したら、アプリが動いているターミナルとは別に、もう 1 つターミナルを開きます。code-server では、メニューの「Terminal」から「New Terminal」を選びます。
    - code-server の場合、下図の [+] から別のターミナルを開けます。

![alt text](images/image2.png)


アプリの起動には十数秒かかるため、待ってから、次の 2 つのコマンドを実行します。


```bash
curl http://localhost:8081/api/info
curl http://localhost:8081/api/todos
```

確認できたら java コマンドを実行したターミナルで `Ctrl+C` で停止します。

> [!NOTE]
> **確認ポイント**: ターミナルに表示されたのは何ですか。起動ログや、ToDo を追加したときのログは表示されましたか(手順 3-2 で理由を確認します)。

## 手順 2: 12-Factor App の観点で問題点を探す

コンテナは「使い捨て」で動かす前提です。コンテナを作り直したり、複数起動したりしても、アプリが同じように動く必要があります。
次の 3 つの観点で `app/` のコードを調べ、問題を見つけてください。

| 観点 | 12-Factor | 見るべき場所 |
|---|---|---|
| 設定 | III. 設定を環境変数に格納する | `application.properties`、`TodoController.java` |
| ログ | XI. ログをイベントストリームとして扱う | `logback-spring.xml` |
| 状態 | VI. プロセスはステートレスにする | `TodoRepository.java` |

まずは自分で探してみてください。ヒントは以下です。

<details>
<summary>ヒント(開く)</summary>

- 環境ごと(開発、テスト、本番)に変えたい値が、コードや設定ファイルに書き込まれていませんか。
- ログはどこに出力されていますか。コンテナの外から `docker logs` で読めますか。
- ToDo のデータはどこに保存されていますか。コンテナを作り直すとどうなりますか。

</details>

## 手順 3: 問題を実際に確認する

見つけた問題を、実際の動作で確かめます。

### 3-1. 設定が固定されている

環境変数 `PORT` で、ポートを 9090 に変えて起動します。

```bash
# Linux / macOS
PORT=9090 java -jar target/app.jar
```

```powershell
# Windows (PowerShell)
$env:PORT="9090"; java -jar target/app.jar
```

別のターミナルで、次の 2 つのコマンドを実行します。

```bash
curl http://localhost:9090/api/info
```

```bash
curl http://localhost:8081/api/info
```

**この手順で期待される結果は、「9090 番には接続できず、8081 番に接続できる」ことです。** このアプリは、問題点を確認するために、ポートの設定が `application.properties` に `server.port=8081` と固定されていて、環境変数 `PORT` を読みません。接続できないのが、想定どおりの(正しい)結果です。

| 接続先 | 期待される結果 | 意味 |
|---|---|---|
| `http://localhost:9090/api/info` | **接続できない。** `curl: (7)` で始まるエラー(`Failed to connect to localhost port 9090` など)が表示される | `PORT=9090` が無視され、9090 番で待ち受けていない |
| `http://localhost:8081/api/info` | **接続できる。** `{"hostname":"...","title":"ToDo App (dev)"}` のような JSON が表示される | 環境変数を指定しても、ポートは 8081 番のまま |

ブラウザーで確認する場合も、同じ結果になります。`http://localhost:9090/` (code-server 環境では `/proxy/9090/`)は、接続できないというエラー画面になり、`http://localhost:8081/` (`/proxy/8081/`)は、ToDo の画面が表示されます。エラー画面の文面は、ブラウザーや環境によって違います。

確認したら、アプリを動かしているターミナルで `Ctrl+C` を押して停止します。

Linux / macOS では、環境変数をコマンドの前に付けて指定したため、元に戻す操作は不要です。Windows (PowerShell) では、ターミナルに環境変数が残るため、次のコマンドで削除します。

```powershell
# Windows (PowerShell)
Remove-Item Env:PORT
```

> [!NOTE]
> 環境変数でポートが変わらないと、コンテナを複数起動するときや、実行基盤からポートを指定されたときに困ります。
> 画面のタイトル(`ToDo App (dev)`)も同様に、環境ごとに変えられません。
### 3-2. ログが標準出力に出ない

アプリをもう一度起動し、画面から ToDo を 1 件追加します。

```bash
java -jar target/app.jar
```

アプリを起動したターミナルには、Spring Boot のバナーだけが表示され、起動ログも ToDo 追加のログも出ません。ログは `logs/app.log` にだけ出力されています。

ログファイルの中身は、**アプリを動かしているターミナルとは別の、もう 1 つのターミナル**で確認します。アプリを動かしているターミナルは、アプリが動いている間は、ほかのコマンドを実行できないためです。code-server では、メニューの「Terminal」から「New Terminal」を選びます。

`logs/app.log` は、アプリを起動したディレクトリ(`module1/app`)の下に作られます。新しいターミナルは、作業用のフォルダ(`/home/ec2-user/environment`)で開くため、先に、`module1/app` に移動します。

```bash
cd ContainerTraining/module1/app
```

自分の PC で実施する場合は、ターミナルを開いた場所によって、移動先のパスが変わります。`app/` ディレクトリ(`pom.xml` がある場所)に移動してください。

`module1/app` で、ログファイルの最後の 5 行を表示します。

```bash
# Linux / macOS
tail -n 5 logs/app.log
```

```powershell
# Windows (PowerShell)
Get-Content logs\app.log -Tail 5
```

起動のログや、ToDo を追加したときのログが、ファイルに出力されていることを確認します。

> [!NOTE]
> コンテナのログは標準出力・標準エラー出力から取得します(`docker logs`)。ファイルに書くと、`docker logs` で読めず、コンテナの書き込み可能レイヤーも膨らみます。

### 3-3. データがローカルファイルに保存されている

3-2 で開いた、別のターミナルの `module1/app` で、`data/todos.json` ができていることを確認します。

```bash
cat data/todos.json
```

アプリを停止して `data` ディレクトリを削除し、再起動します。ToDo は消えます。

コンテナでは、コンテナを削除するとファイルシステムも一緒に消えます。また、同じイメージのコンテナを 2 つ起動すると、それぞれが別の `todos.json` を持ち、画面ごとに見える ToDo が変わってしまいます。

確認が終わったら停止し、`data` と `logs` を削除します。

## 手順 4: アプリを修正する

`app/` を直します。次の 3 つを実施してください。

### 4-1. ポートとタイトルを環境変数から読む

`src/main/resources/application.properties` を次のように変更します。

```properties
spring.application.name=todo-app

# 環境変数 PORT があればそれを使い、なければ 8081 を使う
server.port=${PORT:8081}

# 画面に表示するタイトル。環境変数 APP_TITLE で上書きできる
app.title=${APP_TITLE:ToDo App}
```

`${変数名:既定値}` は「環境変数があればその値、なければ既定値」を意味します。ローカル開発では何も設定せずに動き、コンテナでは環境変数で上書きできます。

次に、`src/main/java/com/example/todo/TodoController.java` を修正し、固定値 `APP_TITLE` の代わりに設定値 `app.title` を使うようにします。次の (1)〜(4) を順に行います。

#### (1) `APP_TITLE` の宣言をコメントにする

固定値 `APP_TITLE` の宣言の行の先頭に `//` を付けて、コメントにします。

```java
// 変更前
private static final String APP_TITLE = "ToDo App (dev)";

// 変更後
//private static final String APP_TITLE = "ToDo App (dev)";
```

#### (2) `appTitle` フィールドを追記する

(1) でコメントにした行のすぐ下に、次の 1 行を**追記**します。設定から受け取ったタイトルを入れるフィールドです。

```java
private final String appTitle;
```

#### (3) 既存のコンストラクター `TodoController` を書き換える

クラスの中にある既存のコンストラクター `TodoController(TodoRepository repository)` を、次の内容で**上書き**します。新しく追加するのではなく、既存のものを置き換えてください。引数に `@Value("${app.title}") String appTitle` を追加し、受け取った値を (2) のフィールドに入れます。

```java
// 変更前
public TodoController(TodoRepository repository) {
    this.repository = repository;
}

// 変更後
public TodoController(TodoRepository repository, @Value("${app.title}") String appTitle) {
    this.repository = repository;
    this.appTitle = appTitle;
}
```

#### (4) `info()` メソッドで `appTitle` を使う

`info()` メソッドの中の `APP_TITLE` を `appTitle` に置き換えます。置き換え忘れると、ビルド時に「シンボルを見つけられません 変数 APP_TITLE」というエラーになります。

```java
// 変更前
"title", APP_TITLE,

// 変更後
"title", appTitle,
```

最後に、ファイルの先頭の import 文の並びに、次の 1 行を追加します。

```java
import org.springframework.beans.factory.annotation.Value;
```

修正後のクラスの先頭部分は次のようになります。

```java
@RestController
@RequestMapping("/api")
public class TodoController {

    // アプリ名と環境名がコードに固定されている
    //private static final String APP_TITLE = "ToDo App (dev)";
    private final String appTitle;

    private final TodoRepository repository;

    public TodoController(TodoRepository repository, @Value("${app.title}") String appTitle) {
        this.repository = repository;
        this.appTitle = appTitle;
    }
```

### 4-2. ログを標準出力に出す

`src/main/resources/logback-spring.xml` を**削除**します。
Spring Boot の既定の設定では、ログは標準出力に出ます。

### 4-3. ローカルファイルへの保存をやめる

`TodoRepository.java` を、ToDo をファイル(`data/todos.json`)ではなくメモリ上に保持する実装に置き換えます。
コードの書き換えは量が多いため、`solution/` の完成形をコピーします。`app/` ディレクトリで実行してください。

```bash
# Linux / macOS
cp ../solution/src/main/java/com/example/todo/TodoRepository.java src/main/java/com/example/todo/
```

```powershell
# Windows (PowerShell)
Copy-Item ..\solution\src\main\java\com\example\todo\TodoRepository.java src\main\java\com\example\todo\
```

コピーしたファイルを開き、変更前のコードと比べて次のポイントを確認します。

| 変更点 | 変更前 | 変更後 |
|---|---|---|
| データの保持場所 | `DATA_FILE`(`data/todos.json`)に JSON で保存 | `ConcurrentHashMap<Long, Todo>` にメモリ上で保持 |
| ID の採番 | ファイルを読み込み、最大の ID に 1 を足す | `AtomicLong` のカウンターで採番 |
| 読み書きの処理 | `load()`/`save()` で毎回ファイルを読み書き | ファイル操作がなくなり、`load()`/`save()` は削除 |
| 排他制御 | メソッドに `synchronized` を付けて排他 | スレッドセーフなクラスを使うため `synchronized` は不要 |

> [!NOTE]
> メモリ保持にするとアプリ再起動でデータは消えます。この教材ではデータベースを使わないため、「状態をプロセスの外に持たない(持つなら外部サービスに置く)」ことを示す簡易的な対応です。実際のアプリでは、データベースなどのバッキングサービスに保存します。

## 手順 5: 修正結果を確認する

ビルドし直して起動します。環境変数でポートとタイトルを変えます。

```bash
# Linux / macOS
./mvnw clean package
PORT=9090 APP_TITLE="Training App" java -jar target/app.jar
```

```powershell
# Windows (PowerShell)
.\mvnw.cmd clean package
$env:PORT="9090"; $env:APP_TITLE="Training App"; java -jar target/app.jar
```

次の点を確認します。

| 確認項目 | 期待する結果 |
|---|---|
| ブラウザーで `http://localhost:9090/` (code-server 環境では `/proxy/9090/`)に接続できる | 画面が表示される |
| 画面のタイトル | `Training App` |
| ToDo を追加したときのターミナル | ログが標準出力に出る |
| `data/`、`logs/` ディレクトリ | 作成されない |
| 環境変数なしで起動した場合 | `8081` で起動し、タイトルは `ToDo App` |

確認が終わったら、アプリを起動したターミナルで `Ctrl+C` を押して停止します。

PowerShell で設定した環境変数は、ターミナルを閉じるまで残ります。次のコマンドで削除してください。Linux / macOS ではコマンドの前に付けた環境変数はそのコマンドにだけ渡されるので、削除は不要です。

```powershell
# Windows (PowerShell)
Remove-Item Env:PORT, Env:APP_TITLE
```

## 手順 6: まとめ(振り返り)

| 観点 | 修正前 | 修正後 |
|---|---|---|
| 設定 | ポートとタイトルがコード/設定ファイルに固定 | 環境変数で上書き可能(既定値あり) |
| ログ | `logs/app.log` に出力 | 標準出力に出力 |
| 状態 | `data/todos.json` に保存 | プロセス内のメモリ(ファイルを持たない) |

修正後のアプリは、`solution/` と同じ内容になります。モジュール 2 以降は `solution/` のアプリを使います。

## 補足

### Spring Boot を外部の Tomcat で動かす場合

この教材は組み込み Tomcat の JAR 形式を使います。WAR 形式にして外部の Tomcat の `webapps/` に配置することも可能ですが、Tomcat のバージョン管理と設定ファイルが別に必要になります。1 コンテナ 1 プロセスの構成には JAR 形式が向いています。

### トラブルシューティング

| 症状 | 対処 |
|---|---|
| `Port 8081 was already in use` | 他のプロセスが 8081 を使っています。停止するか、修正後なら `PORT` で別のポートを指定します |
| `mvnw: Permission denied` | `chmod +x mvnw` を実行します |
| `release version 21 not supported` | JDK のバージョンが 21 未満です。JDK 21 をインストールします |
