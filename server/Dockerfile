FROM eclipse-temurin:17-jre
COPY build/install/server /app
# The server only reads its files and listens on a port above 1024, so it needs no root rights (D88).
RUN useradd --system --no-create-home fridgeboard
USER fridgeboard
EXPOSE 8080
ENTRYPOINT ["/app/bin/server"]
