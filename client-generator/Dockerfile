FROM python:3.12-alpine
WORKDIR /app

RUN addgroup -g 10001 appgroup && \
    adduser -u 10001 -G appgroup -s /bin/sh -D appuser && \
    chown -R appuser:appgroup /app

COPY --chown=appuser:appgroup client_generator.py fleet_generator.py ./
RUN chmod +x client_generator.py

USER appuser

ENV PYTHONUNBUFFERED=1
ENV INGEST_URL=http://app:8080/api/v1/events

ENTRYPOINT ["python3", "client_generator.py"]
CMD ["--mode", "push"]


