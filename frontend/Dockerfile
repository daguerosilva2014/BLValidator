# Etapa 1: compilar el frontend. Node solo se usa para generar los archivos estáticos.
# Misma versión mayor que frontend/.nvmrc.
FROM node:26-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# Etapa 2: Caddy sirve los archivos, reenvía /api al backend y obtiene el certificado TLS.
FROM caddy:2-alpine
COPY Caddyfile /etc/caddy/Caddyfile
COPY --from=build /build/dist /srv
