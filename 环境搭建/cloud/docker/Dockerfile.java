FROM eclipse-temurin:21-jre-jammy
ARG INSTALL_CANVAS_TOOLS=false
RUN if [ "$INSTALL_CANVAS_TOOLS" = "true" ]; then apt-get update && apt-get install -y --no-install-recommends ffmpeg && rm -rf /var/lib/apt/lists/*; fi
WORKDIR /app
COPY application.jar /app/application.jar
ENV JAVA_TOOL_OPTIONS="-Xms128m -Xmx384m -Dfile.encoding=UTF-8"
ENTRYPOINT ["java", "-jar", "/app/application.jar", "--spring.config.additional-location=file:/run/bookworm/application.properties"]
