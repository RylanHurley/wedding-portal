# Built from the top folder: docker build -f server/Dockerfile .
FROM node:24-slim AS web
WORKDIR /app/web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web ./
RUN npm run build

FROM python:3.14-slim AS server
COPY --from=ghcr.io/astral-sh/uv:0.14.0 /uv /usr/local/bin/uv
ENV UV_PYTHON_DOWNLOADS=never UV_LINK_MODE=copy UV_COMPILE_BYTECODE=1
WORKDIR /app/server
COPY server/pyproject.toml server/uv.lock ./
RUN uv sync --frozen --no-dev
COPY server/migrations migrations
COPY server/portal portal

FROM python:3.14-slim
RUN useradd --system portal
WORKDIR /app/server
COPY --from=server /app/server ./
COPY --from=web /app/web/dist /app/web/dist
USER portal
ENV PATH="/app/server/.venv/bin:$PATH" PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1
ENTRYPOINT ["python", "-m", "portal"]
