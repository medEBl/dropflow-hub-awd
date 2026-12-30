# Le site en version de production (utilisé dans le cloud : Backend/cloud)
FROM node:20-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# Le secret sert seulement à construire : le vrai est donné au démarrage
RUN NEXT_OUTPUT=standalone NEXT_TELEMETRY_DISABLED=1 AUTH_SECRET=only-for-this-build npm run build

FROM node:20-alpine
WORKDIR /app
ENV NODE_ENV=production NEXT_TELEMETRY_DISABLED=1 HOSTNAME=0.0.0.0 PORT=3000
COPY --from=build --chown=node:node /app/.next/standalone ./
COPY --from=build --chown=node:node /app/.next/static ./.next/static
USER node
EXPOSE 3000
CMD ["node", "server.js"]
