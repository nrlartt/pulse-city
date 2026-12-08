FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production
ENV PORT=8080
ENV PULSE_PROXY_HOST=0.0.0.0
COPY package.json ./
COPY src ./src
USER node
EXPOSE 8080
CMD ["node", "src/node.ts"]
