FROM python:3.12-slim
WORKDIR /opt/nova/apps/ai-engine
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1
RUN adduser --disabled-password --gecos "" nova
COPY README.md pyproject.toml ./
COPY app app
COPY alembic.ini ./
COPY alembic alembic
RUN pip install --no-cache-dir ".[db]"
USER nova
EXPOSE 8000
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
