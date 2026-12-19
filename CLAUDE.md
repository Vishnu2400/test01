# Project notes for Claude

## What this is
A local card payments platform for learning and interview practice: 11 Spring Boot services
(Java 21, Maven multi-module), Kafka, Postgres, Redis, and Prometheus / Grafana / Loki / Tempo.
Built from a 7-step plan; all steps are done. Branch: `claude/new-branch-wxix4c`.

- Overview, ports, demo keys and test cards: `README.md`
- 12 practice incidents and how to investigate each: `docs/SCENARIOS.md`
- 16 real-life cases for building interview stories: `docs/SCENARIO_CASES.md`
- Postman collection: `postman/`

## About the user
- Runs everything on **Windows, Command Prompt**, in `C:\Users\lvish\Downloads\payments-platform`.
- **No Maven or Java installed** on the PC. Build inside Docker instead:
  `docker run --rm -v "%cd%":/app -v maven-repo:/root/.m2 -w /app maven:3.9-eclipse-temurin-21 mvn -q -DskipTests package`
  (one service only: add `-pl ledger-service -am`). Then `docker compose up -d --build`.
- No `make` on Windows: give plain `docker compose` / `curl` commands, not `make` targets.
- Docker Desktop must show "Engine running" first, or commands fail with "error during connect".
- Wants **simple, everyday English** and **one step at a time**. Often talks by voice.
- Uses **Loki** for logs (Grafana → Explore). Decided against adding Splunk for now.
- Learning goal: practise incidents like a real engineer and turn them into interview stories.

## Useful commands (Windows cmd)
- Start / stop: `docker compose up -d` / `docker compose stop`
- Traffic: `curl -X POST "http://localhost:8090/sim/start?tps=20"`, `.../sim/stop`, `curl http://localhost:8090/sim/status`
- Incident on: `curl -X POST "http://localhost:8090/sim/scenario/NAME?enabled=true"`
- All incidents off: `curl -X POST "http://localhost:8090/sim/scenario/reset"`
- Settle + reconcile now: `curl -X POST http://localhost:8090/sim/settle-now`
- Grafana: http://localhost:3000 (admin / admin)

## Progress so far
- Platform runs on the user's PC.
- **ledger-consumer-crash:** worked through it. The user commented out the bug in
  `LedgerEventsListener.java` on their PC (a local change, not committed) and redeployed the ledger.
  Replaying the `payment.events.dlq` messages was explained but not confirmed done.
- After a PC restart, the DLQ alert (`notifications.dlq`) and the circuit breaker alert fired. Both
  were most likely from services starting at different times, and should clear on their own.
- **duplicate-payments:** started (steps 1–7 given). Next: confirm `DUPLICATE` recon exceptions.

## Ideas for later
- Merge the branch into `main` with a pull request (only when the user asks).
- Deploy to AWS (free tier; the stack may need trimming).
- Try Kubernetes (Docker Desktop's built-in Kubernetes, or minikube).
- Splunk, maybe through a friend's account.
