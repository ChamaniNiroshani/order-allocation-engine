# syntax=docker/dockerfile:1

# ---- Build stage: Node builds the static files ---------------------------------------------------------------
FROM node:22-alpine AS build
WORKDIR /app

# Dependencies in their own layer: only re-downloaded when package.json or the lock file change.
COPY package.json package-lock.json ./
RUN npm ci

COPY . .
# tsc -b type-checks, then Vite writes dist/. Lint is a separate CI step.
RUN npm run build

# ---- Runtime stage: nginx serves dist/ and forwards the API to the app -----------------------------------------
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
