# syntax=docker/dockerfile:1
#
# DriveHub web image (Next.js, API mode). Multi-stage:
#   1. deps    - install node_modules from the lockfile (cached until package.json/lockfile change)
#   2. build   - next build -> .next/standalone (server.js + only the files it needs)
#   3. runtime - plain Node + the standalone output; no pnpm, no source, no dev dependencies
#
# Build:  docker build -t drivehub/frontend:0.1.0 .   (compose.yaml builds its own :dev with a different API URL)
#
# NEXT_PUBLIC_API_URL is the API address the BROWSER calls. Next.js copies it into the JavaScript
# bundle at build time, so it is a build argument: changing it means rebuilding the image.
# API_URL (used by server-side rendering inside the container) is read at runtime: set it with -e / env.

############################ base ############################
FROM node:22-alpine AS base
# corepack installs the exact pnpm version pinned in package.json ("packageManager").
ENV COREPACK_ENABLE_DOWNLOAD_PROMPT=0 \
    NEXT_TELEMETRY_DISABLED=1
RUN corepack enable
WORKDIR /app

############################ 1. deps ############################
FROM base AS deps
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
# Slow-network friendly: pnpm's default of 16 parallel downloads with a 60 s timeout caused
# ECONNRESET / ERR_SOCKET_TIMEOUT on a ~1 MB/s line. Fewer parallel fetches, longer timeout, more retries.
# Packages already in the cache mount are not downloaded again, so a re-run resumes.
ENV npm_config_fetch_timeout=300000 \
    npm_config_fetch_retries=5
RUN --mount=type=cache,id=pnpm-store,target=/root/.local/share/pnpm/store \
    pnpm install --frozen-lockfile --network-concurrency=4

############################ 2. build ############################
FROM base AS build
COPY --from=deps /app/node_modules ./node_modules
COPY . .
# Default: relative, so the browser calls the API on whatever host served the page. Works wherever a
# gateway serves the site and /api on one origin (Kubernetes). compose.yaml overrides it with
# http://localhost:8080/api/v1 because there the API is on a different port.
ARG NEXT_PUBLIC_API_URL=/api/v1
ENV NEXT_PUBLIC_DATA_SOURCE=api \
    NEXT_PUBLIC_API_URL=${NEXT_PUBLIC_API_URL} \
    NEXT_OUTPUT=standalone
RUN pnpm build

############################ 3. runtime ############################
FROM node:22-alpine AS runtime
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3000 \
    HOSTNAME=0.0.0.0

# Same non-root numeric UID convention as the backend image.
RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app app

# standalone/ holds server.js and a trimmed node_modules; static assets and public/ are
# not included by Next.js and must be copied next to it.
COPY --from=build --chown=10001:10001 /app/.next/standalone ./
COPY --from=build --chown=10001:10001 /app/.next/static ./.next/static
COPY --from=build --chown=10001:10001 /app/public ./public

USER 10001
EXPOSE 3000
CMD ["node", "server.js"]
