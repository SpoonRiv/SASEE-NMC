# ---- 阶段 1：Node 构建前端静态资源 ----
FROM node:20-alpine AS frontend-build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# ---- 阶段 2：JDK 21 编译 Java 后端 ----
FROM eclipse-temurin:21-jdk-alpine AS java-build
WORKDIR /build
COPY api/src/main/java ./api/src/main/java
RUN find api/src/main/java -type f -name '._*' -delete \
    && mkdir -p api/out \
    && javac --release 21 -d api/out $(find api/src/main/java -type f -name '*.java' ! -name '._*')

# ---- 阶段 3：JRE 运行时（含 sqlite3，数据持久化在 /data）----
FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache sqlite
ENV SASEE_NMC_DB_PATH=/data/media_center.db \
    SASEE_NMC_STATIC_DIR=/app/dist \
    PORT=8080
WORKDIR /app
COPY api/database ./api/database
COPY --from=java-build /build/api/out ./api/out
COPY --from=frontend-build /build/dist ./dist
EXPOSE 8080
CMD ["java", "-cp", "/app/api/out", "org.sasee.nmc.MediaCenterApplication"]
