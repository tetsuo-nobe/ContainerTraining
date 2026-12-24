# モジュール3 の完成形: マルチステージビルド
# (dockerfiles/ に途中の段階の Dockerfile がある)

# ---- ビルドステージ: JDK と Maven で JAR を作る ----
FROM maven:3.9.16-eclipse-temurin-21 AS build

WORKDIR /app

# 依存関係の定義を先にコピーし、依存ライブラリを取得する
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B dependency:go-offline

# ソースコードをコピーしてビルドする
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B package -DskipTests

# ---- 実行ステージ: JRE だけのイメージに JAR をコピーする ----
FROM eclipse-temurin:21.0.13_9-jre

WORKDIR /app

# ビルドステージで作った JAR だけをコピーする(ソースや Maven は含まれない)
COPY --from=build /app/target/app.jar app.jar

ENV APP_TITLE="ToDo App (Docker)"

EXPOSE 8081

CMD ["java", "-jar", "app.jar"]
