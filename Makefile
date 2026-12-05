.PHONY: run test smoke benchmark web-build docker-build docker-run

run: test smoke

test:
	cd backend && ./mvnw -B test

smoke:
	cd backend && ./mvnw -B -DskipTests package && java -jar voiceguard-api/target/voiceguard-api-0.1.0-SNAPSHOT.jar --smoke

benchmark:
	cd backend && ./mvnw -B -DskipTests package && java -jar voiceguard-api/target/voiceguard-api-0.1.0-SNAPSHOT.jar --benchmark --count=10000 --concurrency=16

web-build:
	npm run build --workspace=@voiceguard/web

docker-build:
	docker build -t voiceguard:latest .

docker-run: docker-build
	docker run --rm voiceguard:latest
