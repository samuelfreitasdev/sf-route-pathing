CREATE TABLE track (
	id          uuid PRIMARY KEY,
	source      text NOT NULL,
	vehicle     text NOT NULL,
	name        text NOT NULL,
	status      text NOT NULL,
	file_digest text,
	match       text,
	error       text,
	created_at  timestamptz NOT NULL,
	updated_at  timestamptz NOT NULL
);
CREATE UNIQUE INDEX track_source_file ON track (source, file_digest);
CREATE INDEX track_source_created ON track (source, created_at DESC);
CREATE INDEX track_waiting ON track (status, updated_at);

CREATE TABLE track_point (
	track_id  uuid NOT NULL REFERENCES track (id) ON DELETE CASCADE,
	sequence  int NOT NULL,
	latitude  double precision NOT NULL,
	longitude double precision NOT NULL,
	time      timestamptz NOT NULL,
	speed     double precision,
	accuracy  double precision,
	rejected  text,
	PRIMARY KEY (track_id, sequence)
);
