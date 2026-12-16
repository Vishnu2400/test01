# Payments platform helper commands. Run "make help" for the list.
SIM_URL ?= http://localhost:8090
TPS ?= 20

.PHONY: help build test it up infra down clean logs ps sim-start sim-stop sim-status scenario reset

help:
	@echo "make build        - build all jars (skips tests)"
	@echo "make test         - run unit tests"
	@echo "make it           - run unit + Testcontainers integration tests (needs Docker)"
	@echo "make up           - build jars and start everything with Docker Compose"
	@echo "make infra        - start only Postgres, Kafka and Redis"
	@echo "make down         - stop everything (keeps data)"
	@echo "make clean        - stop everything and delete all data volumes"
	@echo "make logs s=payment-service - follow logs (all services if s is empty)"
	@echo "make sim-start TPS=20 / make sim-stop / make sim-status"
	@echo "make scenario name=issuer-slow on=true"
	@echo "make reset        - switch every failure scenario off"

build:
	mvn -q -DskipTests package

test:
	mvn test

it:
	mvn verify

up: build
	docker compose up -d --build

infra:
	docker compose up -d postgres kafka kafka-init redis

down:
	docker compose down

clean:
	docker compose down -v

logs:
	docker compose logs -f $(s)

ps:
	docker compose ps

sim-start:
	curl -s -X POST "$(SIM_URL)/sim/start?tps=$(TPS)"; echo

sim-stop:
	curl -s -X POST "$(SIM_URL)/sim/stop"; echo

sim-status:
	curl -s "$(SIM_URL)/sim/status"; echo

scenario:
	curl -s -X POST "$(SIM_URL)/sim/scenario/$(name)?enabled=$(if $(on),$(on),true)"; echo

reset:
	curl -s -X POST "$(SIM_URL)/sim/scenario/reset"; echo
