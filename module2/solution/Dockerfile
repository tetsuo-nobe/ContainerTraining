# モジュール2: 素朴な Dockerfile
# 以降のモジュールで改善するときの比較の基準にする。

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
