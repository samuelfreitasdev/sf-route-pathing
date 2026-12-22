ALTER TABLE route_plan ADD COLUMN avoid text NOT NULL DEFAULT '[]';
ALTER TABLE route_job ADD COLUMN avoid text NOT NULL DEFAULT '[]';
