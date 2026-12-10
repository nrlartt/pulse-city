FROM nginx:stable-alpine

ENV PORT=8080
ENV NGINX_ENVSUBST_FILTER=^PORT$

COPY default.conf.template /etc/nginx/templates/default.conf.template
COPY dist/ /usr/share/nginx/html/
