FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /app

COPY requirements.txt ./requirements.txt
RUN pip install --no-cache-dir --upgrade pip \
    && pip install --no-cache-dir -r requirements.txt

COPY app ./app
COPY agents ./agents
COPY api ./api
COPY exceptions ./exceptions
COPY evaluation ./evaluation
COPY guardrails ./guardrails
COPY knowledge_base ./knowledge_base
COPY memory ./memory
COPY models ./models
COPY observability ./observability
COPY prompts ./prompts
COPY routers ./routers
COPY schemas ./schemas
COPY services ./services
COPY tools ./tools
COPY utils ./utils
COPY workflows ./workflows
RUN useradd --create-home --uid 10001 appuser
USER 10001:10001

EXPOSE 8000
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
