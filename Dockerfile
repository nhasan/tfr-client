# Build the distribution first, where there's room for Gradle:
#   ./gradlew installDist
# then build the image from it:
#   docker build -t pr0t0n/tfr-client-flightintel .
FROM eclipse-temurin:21-jre-alpine

USER nobody
WORKDIR /app
COPY --chown=nobody:nobody build/install/tfr-client ./

ENTRYPOINT ["/app/bin/tfr-client"]
