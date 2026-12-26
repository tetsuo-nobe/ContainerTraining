# モジュール5 の完成形: 非 root のユーザーで実行するマルチステージビルド
# 実行ステージのベースイメージは、ビルド引数 BASE_IMAGE で指定する(Ubuntu ベースのイメージを想定)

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