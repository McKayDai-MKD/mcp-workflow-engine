# 构建上下文 = pulse-platform/（含 strapi/ 与 packages/），构建命令：
#   docker build -f strapi/Dockerfile -t pulse-strapi:0.1.0 .
# @pulse/workflow-editor 是 file:../packages/workflow-editor 依赖：npm ci 的 resolved 指向 /packages，
# 而 node_modules/@pulse 下的符号链接指向 ../../../packages = /opt/packages，故两处都 COPY。

# Stage 1: Build (includes devDependencies for TypeScript compilation)
FROM node:20-slim AS build
WORKDIR /opt/app
# better-sqlite3 原生模块需要 node-gyp 编译工具链（python3/make/g++）
# 用 slim(Debian/glibc) 而非 alpine(musl)：alpine 的 node-gyp 要去 unofficial-builds.nodejs.org 下载 headers（被墙超时）
RUN apt-get update && apt-get install -y --no-install-recommends python3 make g++ && rm -rf /var/lib/apt/lists/*
COPY strapi/package.json strapi/package-lock.json ./
COPY strapi/.npmrc ./
COPY packages/ /packages/
COPY packages/ /opt/packages/
RUN npm ci --no-audit --no-fund || npm install --no-audit --no-fund
COPY strapi/ .
RUN npm run build
# 插件 server 代码（.js）被 tsconfig 的 exclude("src/plugins/**") 排除，需手动拷进 dist
COPY strapi/src/plugins/ /opt/app/dist/src/plugins/

# Stage 2: Production (minimal image)
FROM node:20-slim
WORKDIR /opt/app
RUN apt-get update && apt-get install -y --no-install-recommends python3 make g++ && rm -rf /var/lib/apt/lists/*
COPY strapi/package.json strapi/package-lock.json ./
COPY strapi/.npmrc ./
COPY packages/ /packages/
COPY packages/ /opt/packages/
RUN npm ci --only=production --no-audit --no-fund || npm install --omit=dev --no-audit --no-fund
COPY strapi/tsconfig.json ./tsconfig.json
COPY --from=build /opt/app/dist ./dist
COPY --from=build /opt/app/public ./public
# 插件 resolve 是相对 appDir(/opt/app) 的 ./src/plugins/...，需在 src/plugins 下提供 server 代码
COPY strapi/src/plugins/ /opt/app/src/plugins/

EXPOSE 1337

CMD ["node", "node_modules/.bin/strapi", "start"]
