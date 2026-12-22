.DEFAULT_GOAL := help
SHELL := /bin/sh

# mise gives the right JDK when it is installed; without it, the JDK on the PATH is used
MISE := $(shell command -v mise >/dev/null 2>&1 && echo mise exec --)
GRADLE := cd backend && $(MISE) ./gradlew
COMPOSE := docker compose
ALL_PROFILES := --profile redis --profile pgrouting --profile observability
APP_PORT := $(or $(shell sed -n 's/^APP_PORT=//p' .env 2>/dev/null),8080)
# reads the first key of ROUTE_API_KEYS without printing it
READ_KEY := sed -n 's/^ROUTE_API_KEYS=[^:]*:\([^,]*\).*/\1/p' .env

.PHONY: help setup build test format check compose-check run-local docker-build graph map-update up up-redis up-all \
	infra-up routing-db-up down logs ps health route web-install web-dev web-build web-test sim-test simulate evaluate compare up-pgrouting perf ios-test ios-project ios-build clean clean-data

help: ## Show this help
	@awk -F':.*## ' '/^[a-z-]+:.*## /{printf "  make %-15s %s\n", $$1, $$2}' $(MAKEFILE_LIST)

## configure

setup: .env ## Create .env with random secrets and install the JDK (web development also needs Node 24+)
	@if command -v mise >/dev/null 2>&1; then mise install; else echo "mise not found: install JDK 25 yourself"; fi

.env:
	@awk '/CHANGE_ME/ { cmd = "openssl rand -hex 24"; cmd | getline secret; close(cmd); sub(/CHANGE_ME/, secret) } { print }' .env.example > .env
	@chmod 600 .env
	@echo ".env created"

## build and test

build: ## Compile, test and check formatting of the backend (tests need Docker)
	$(GRADLE) build

test: ## Run the backend tests (need Docker; use a small made-up map)
	$(GRADLE) test

format: ## Format the backend code
	$(GRADLE) spotlessApply

check: compose-check web-test web-build sim-test ## Format, build, test and validate everything
	$(GRADLE) spotlessApply build

compose-check: ## Validate the Compose files
	@$(COMPOSE) $(ALL_PROFILES) config --quiet && echo "compose files ok"

## web interface

web/node_modules: web/package-lock.json
	cd web && $(MISE) npm ci --no-audit --no-fund
	@touch web/node_modules

web-install: web/node_modules ## Install the web dependencies

web-dev: web/node_modules ## Web interface with live reload on http://localhost:5173 (needs the API; sends the key in .env)
	@export API_KEY=$$($(READ_KEY)) API_URL=http://localhost:$(APP_PORT); cd web && $(MISE) npm run dev

web-build: web/node_modules ## Type-check and build the web interface
	cd web && $(MISE) npm run build

web-test: web/node_modules ## Run the web tests
	cd web && $(MISE) npm test

## simulator

sim-test: ## Run the simulator tests
	cd simulator && python3 -B -m unittest -q

simulate: .env ## Make up GPS trips and import them (SEED=1 TRIPS=3; needs the API running)
	@ROUTE_API_KEY=$$($(READ_KEY)) python3 -B simulator/simulate.py --api http://localhost:$(APP_PORT) \
		--seed $(or $(SEED),1) --trips $(or $(TRIPS),3) --upload

evaluate: .env ## Compare predicted times with the simulator's true speeds (TRIPS=50; needs the API running)
	@ROUTE_API_KEY=$$($(READ_KEY)) python3 -B simulator/evaluate.py --api http://localhost:$(APP_PORT) --trips $(or $(TRIPS),50)

ios-test: ## Run the tests of the iOS app's logic (macOS with Xcode)
	cd ios/TrackKit && swift test

ios-project: ## Generate the Xcode project of the iOS app (needs XcodeGen: brew install xcodegen)
	cd ios && xcodegen generate

ios-build: ios-project ## Build the iOS app for the simulator
	cd ios && xcodebuild -project RouteRecorder.xcodeproj -scheme RouteRecorder \
		-destination 'generic/platform=iOS Simulator' -derivedDataPath build CODE_SIGNING_ALLOWED=NO -quiet build

PERF_SOLVER := $(or $(SOLVER),graphhopper)
PERF_QUEUE := $(or $(QUEUE),postgres)
PERF := PERF_QUEUE=$(PERF_QUEUE) PERF_ROUTING_DB_HOST=$(if $(filter pgrouting,$(PERF_SOLVER)),routing-db) \
	docker compose -f $(CURDIR)/compose.performance.yaml \
	$(if $(filter pgrouting,$(PERF_SOLVER)),--profile pgrouting) $(if $(filter redis,$(PERF_QUEUE)),--profile redis)

perf: ## Load and reliability tests on a separate copy (SCENARIOS=, SOLVER=pgrouting, QUEUE=redis, RATE=, SECONDS=, JOBS=)
	$(PERF) up --build --detach --wait app
	@cd backend && PERF_KEY=local-performance-key PERF_SOLVER=$(PERF_SOLVER) PERF_QUEUE=$(PERF_QUEUE) \
		PERF_RATE=$(or $(RATE),20) PERF_SECONDS=$(or $(SECONDS),60) PERF_JOBS=$(or $(JOBS),900) \
		PERF_KILL="env $(subst \,,$(PERF)) kill app" PERF_START="env $(subst \,,$(PERF)) up --detach --wait --no-deps app" \
		$(MISE) ./gradlew -q :tests:route-performance:run --args="$(or $(SCENARIOS),smoke load stress spike jobs recovery)"; \
		status=$$?; $(PERF) --profile pgrouting --profile redis down --volumes; exit $$status

compare: .env ## Compare graphhopper and pgrouting (TRIPS=20; needs make up-pgrouting)
	@ROUTE_API_KEY=$$($(READ_KEY)) python3 -B simulator/compare.py --api http://localhost:$(APP_PORT) --trips $(or $(TRIPS),20)

## run

run-local: .env ## Run the API without the map (straight-line solver), with PostgreSQL in Docker
	$(COMPOSE) up --detach --wait db
	@set -a && . ./.env && set +a && cd backend && \
		ROUTE_DEFAULT_SOLVER=haversine $(MISE) ./gradlew :services:route-app:bootRun

docker-build: ## Build the application images
	$(COMPOSE) build

graph: ## Build the graph, downloading the map (~450 MB) only the first time
	$(COMPOSE) run --build --rm sf-maps

map-update: ## Download a newer map and rebuild the graph
	$(COMPOSE) run --build --rm -e FORCE_DOWNLOAD=true sf-maps

up: .env ## Start the API and web interface (builds the graph first, if needed)
	$(COMPOSE) up --build --detach --wait sf-route-pathing
	@echo "http://localhost:$(APP_PORT)"

up-redis: .env ## The same, using Redis Streams as the job queue
	ROUTE_QUEUE_TYPE=redis $(COMPOSE) --profile redis up --build --detach --wait sf-route-pathing redis
	@echo "http://localhost:$(APP_PORT) (queue: redis)"

up-all: .env ## Start everything with metrics, logs, traces and dashboards
	MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT=http://alloy:4318/v1/traces \
		$(COMPOSE) --profile observability up --build --detach --wait
	@echo "App http://localhost:$(APP_PORT) | Grafana http://localhost:3000 (admin, password in .env) | Prometheus http://localhost:9090"

up-pgrouting: .env ## Like up-all, plus the pgrouting solver and its database
	ROUTE_ROUTING_DB_HOST=routing-db MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT=http://alloy:4318/v1/traces \
		$(COMPOSE) --profile observability --profile pgrouting up --build --detach --wait

infra-up: .env ## Start only PostgreSQL and Redis, for development
	$(COMPOSE) --profile redis up --detach --wait db redis

routing-db-up: .env ## Start the pgRouting database (used from phase 5)
	$(COMPOSE) --profile pgrouting up --detach routing-db

down: ## Stop everything, keeping the data
	$(COMPOSE) $(ALL_PROFILES) down

logs: ## Follow the logs
	$(COMPOSE) $(ALL_PROFILES) logs --follow --tail=100

ps: ## List the containers
	$(COMPOSE) $(ALL_PROFILES) ps --all

health: ## Ask the running API whether it is ready
	$(COMPOSE) exec sf-route-pathing curl -fsS http://localhost:8081/actuator/health

route: ## Ask for a sample route in Fortaleza (VEHICLE=car|motorcycle|truck)
	@key=$$($(READ_KEY)); \
	printf 'header = "X-API-Key: %s"\n' "$$key" | curl -sS --config - \
		-H 'Content-Type: application/json' \
		-d '{"points":[{"latitude":-3.7319,"longitude":-38.5267},{"latitude":-3.7436,"longitude":-38.4996}],"vehicle":"$(or $(VEHICLE),car)"}' \
		http://localhost:$(APP_PORT)/api/v1/routes; echo

## cleanup

clean: ## Remove build output
	$(GRADLE) clean

clean-data: ## Delete the map, graphs and database volumes (needs CONFIRM=yes)
	@test "$(CONFIRM)" = "yes" || { echo "this deletes the downloaded map, the graphs and the databases: make clean-data CONFIRM=yes"; exit 1; }
	$(COMPOSE) $(ALL_PROFILES) down --volumes
