FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
COPY application.jar /app/application.jar
ENV JAVA_TOOL_OPTIONS="-Xms128m -Xmx384m -Dfile.encoding=UTF-8"
ENTRYPOINT ["java", "-jar", "/app/application.jar", "--spring.config.additional-location=file:/run/bookworm/application.properties"]
