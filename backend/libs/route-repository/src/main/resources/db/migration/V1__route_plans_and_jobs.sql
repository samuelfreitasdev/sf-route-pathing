CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE route_plan (
	id               uuid PRIMARY KEY,
	source           text NOT NULL,
	solver           text NOT NULL,
	vehicle          text NOT NULL,
	points           text NOT NULL,
	legs             text NOT NULL,
	distance_meters  double precision NOT NULL,
	duration_seconds double precision NOT NULL,
	graph_key        text,
	path             geometry(LineString, 4326) NOT NULL,
	created_at       timestamptz NOT NULL
);
CREATE INDEX route_plan_source_created ON route_plan (source, created_at DESC);

CREATE TABLE route_job (
	id          uuid PRIMARY KEY,
	source      text NOT NULL,
	status      text NOT NULL,
	points      text NOT NULL,
	vehicle     text NOT NULL,
	solvers     text NOT NULL,
	attempts    int NOT NULL,
	plan_ids    text NOT NULL,
	error       text,
	lease_until timestamptz,
	created_at  timestamptz NOT NULL,
	updated_at  timestamptz NOT NULL
);
CREATE INDEX route_job_status ON route_job (status, updated_at);

-- used only by the PostgreSQL implementation of the queue
CREATE TABLE route_queue (
	id     bigserial PRIMARY KEY,
	job_id uuid NOT NULL
);
