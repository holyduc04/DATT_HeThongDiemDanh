FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        build-essential \
        cmake \
        libboost-all-dev \
        libopenblas-dev \
        liblapack-dev \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt .
RUN pip install --no-cache-dir --timeout 300 --retries 10 -r requirements.txt
RUN pip install --no-cache-dir --timeout 300 --retries 10 fastembed==0.4.2

COPY app.py config.py config.json detector.py embedder.py liveness.py rf_liveness.py text_embedder.py verify_pipeline.py worker.py ./
COPY models/ ./models/
RUN mkdir -p /app/model-cache

EXPOSE 5000
CMD ["python", "app.py"]
