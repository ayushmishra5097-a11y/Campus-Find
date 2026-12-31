# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

COPY pom.xml ./
COPY src ./src
COPY public ./public

RUN mvn -q -DskipTests package dependency:copy-dependencies -DoutputDirectory=/build/dependencies

FROM eclipse-temurin:21-jre
WORKDIR /app

COPY --from=build /build/target/classes ./out
COPY --from=build /build/dependencies ./lib
COPY --from=build /build/public ./public

# Public photos use Cloudinary; private evidence and repository snapshots use Neon.
# Local upload directories are temporary staging/cache paths on Render's free filesystem.
RUN mkdir -p ./data ./uploads/items ./uploads/private

ENV APP_ENV=prod HOST=0.0.0.0 PORT=8080
EXPOSE 8080

CMD ["java","-cp","out:lib/*","com.campusfind.Main"]
