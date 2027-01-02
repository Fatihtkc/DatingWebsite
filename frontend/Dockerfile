# syntax=docker/dockerfile:1
# The built app and the web server (Caddy) that serves it and forwards /api, /uploads and /chat to the backend.
FROM node:22-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY . .
# Public values: they end up in the browser bundle.
ARG VITE_API_BASE_URL
ARG VITE_FIREBASE_API_KEY=
ARG VITE_FIREBASE_AUTH_DOMAIN=
ARG VITE_FIREBASE_PROJECT_ID=
ARG VITE_FIREBASE_STORAGE_BUCKET=
ARG VITE_FIREBASE_MESSAGING_SENDER_ID=
ARG VITE_FIREBASE_APP_ID=
ARG VITE_FIREBASE_VAPID_KEY=
RUN npm run build

FROM caddy:2-alpine
COPY --from=build /src/dist /srv
