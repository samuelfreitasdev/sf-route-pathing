-- height, width and weight informed for the vehicle, as JSON; null when none was
ALTER TABLE route_plan ADD COLUMN size text;
ALTER TABLE route_job ADD COLUMN size text;
ALTER TABLE track ADD COLUMN size text;
