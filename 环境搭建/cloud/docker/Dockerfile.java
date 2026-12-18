FROM eclipse-temurin:21-jre-jammy
ARG INSTALL_CANVAS_TOOLS=false
RUN if [ "$INSTALL_CANVAS_TOOLS" = "true" ]; then \
      set -eu; \
      for source in /etc/apt/sources.list /etc/apt/sources.list.d/ubuntu.sources; do \
        if [ -f "$source" ]; then \
          sed -i 's|http://archive.ubuntu.com/ubuntu|http://mirrors.aliyun.com/ubuntu|g; s|http://security.ubuntu.com/ubuntu|http://mirrors.aliyun.com/ubuntu|g' "$source"; \
        fi; \
      done; \
      installed=0; \
      for attempt in 1 2 3 4 5; do \
        if apt-get update && apt-get install -y --no-install-recommends ffmpeg; then \
          installed=1; \
          break; \
        fi; \
        sleep 8; \
      done; \
      [ "$installed" = "1" ]; \
      command -v ffmpeg >/dev/null; \
      rm -rf /var/lib/apt/lists/*; \
    fi
WORKDIR /app
COPY application.jar /app/application.jar
ENV JAVA_TOOL_OPTIONS="-Xms128m -Xmx384m -Dfile.encoding=UTF-8"
ENTRYPOINT ["java", "-jar", "/app/application.jar", "--spring.config.additional-location=file:/run/bookworm/application.properties"]
