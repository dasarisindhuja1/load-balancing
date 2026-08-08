Java Load Balancer

This lightweight Java load balancer forwards HTTP requests to backend services using either `round_robin` or `random` algorithms.

Configuration
- `lb-config.properties` (in `src/main/resources`) contains:
  - `algorithm=round_robin` or `random`
  - `backends=backend1:7070,backend2:7070,...`

Build and run with Docker Compose from repository root:

```bash
docker-compose build loadbalancer
docker-compose up -d
```

Or build the image directly:

```bash
cd java-load-balancer
mvn package
docker build -t java-load-balancer:latest .
docker run -p 7070:8080 java-load-balancer:latest
```

The load balancer listens on port `8080` inside the container (mapped to host `7070` by the compose file).
