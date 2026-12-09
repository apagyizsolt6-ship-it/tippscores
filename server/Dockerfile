FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY tippserver ./tippserver
ENV DB_PATH=/data/tippserver.db
VOLUME ["/data"]
EXPOSE 8080
# Egyetlen folyamat: a háttérciklus ebben a folyamatban fut (több szálas kiszolgálás).
# A port a PORT változóból jön (Render ezt adja), egyébként 8080.
CMD ["sh", "-c", "exec gunicorn -w 1 --threads 4 -b 0.0.0.0:${PORT:-8080} 'tippserver.api:create_app()'"]
