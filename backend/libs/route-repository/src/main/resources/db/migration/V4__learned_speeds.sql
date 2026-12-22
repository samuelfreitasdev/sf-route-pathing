CREATE TABLE speed_observation (
	track_id uuid NOT NULL REFERENCES track (id) ON DELETE CASCADE,
	vehicle  text NOT NULL,
	way_id   bigint NOT NULL,
	from_lat double precision NOT NULL,
	from_lon double precision NOT NULL,
	to_lat   double precision NOT NULL,
	to_lon   double precision NOT NULL,
	band     text NOT NULL,
	meters   double precision NOT NULL,
	seconds  double precision NOT NULL
);
CREATE INDEX speed_observation_track ON speed_observation (track_id);

CREATE TABLE calibration (
	version      serial PRIMARY KEY,
	created_at   timestamptz NOT NULL,
	segments     int NOT NULL,
	observations int NOT NULL
);

CREATE TABLE calibration_speed (
	version  int NOT NULL REFERENCES calibration (version) ON DELETE CASCADE,
	vehicle  text NOT NULL,
	way_id   bigint NOT NULL,
	from_lat double precision NOT NULL,
	from_lon double precision NOT NULL,
	to_lat   double precision NOT NULL,
	to_lon   double precision NOT NULL,
	band     text NOT NULL,
	speed    double precision NOT NULL,
	samples  int NOT NULL
);
CREATE INDEX calibration_speed_version ON calibration_speed (version);

ALTER TABLE route_plan ADD COLUMN departure_time timestamptz;
ALTER TABLE route_job ADD COLUMN departure_time timestamptz;

-- recordings matched before speeds were measured are matched again
UPDATE track SET status = 'COMPLETED', updated_at = now() WHERE status = 'MATCHED';
