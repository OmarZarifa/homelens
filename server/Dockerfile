FROM python:3.12-slim

WORKDIR /app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY app ./app
COPY run.py .

ENV HOMELENS_HOST=0.0.0.0
ENV HOMELENS_PORT=8080
ENV HOMELENS_STORAGE_DIR=/data/storage
ENV HOMELENS_DB_PATH=/data/db/homelens.db

EXPOSE 8080

CMD ["python", "run.py"]
