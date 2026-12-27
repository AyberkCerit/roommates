# Derleme. Maven ve bağımlılıklar BuildKit önbelleğinde kalır: ikinci derleme internet istemez.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN --mount=type=cache,target=/root/.m2 sh mvnw -B -q -DskipTests package

# Jar katmanlara ayrılır: kod değişince bağımlılık katmanı yeniden yazılmaz.
FROM eclipse-temurin:25-jre AS extract
WORKDIR /work
COPY --from=build /src/target/roommates-*.jar application.jar
RUN java -Djarmode=tools -jar application.jar extract --layers --destination extracted

# Çalışma: root olmayan kullanıcı; yazabildiği tek yer koç indeksinin klasörü.
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --uid 10001 --no-create-home roommates && mkdir data && chown roommates data
COPY --from=extract /work/extracted/dependencies/ ./
COPY --from=extract /work/extracted/spring-boot-loader/ ./
COPY --from=extract /work/extracted/snapshot-dependencies/ ./
COPY --from=extract /work/extracted/application/ ./
USER 10001
EXPOSE 8080
# Bellek biterse süreç kapansın: yoksa Tomcat'in bağlantı kabul eden iş parçacığı ölür, süreç ise açık kalır ve
# yeniden başlatma kuralı çalışmaz.
ENTRYPOINT ["java", "-XX:+ExitOnOutOfMemoryError", "-jar", "application.jar"]
