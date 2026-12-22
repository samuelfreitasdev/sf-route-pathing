#!/bin/sh
# Downloads the Northeast Brazil map, cuts out Ceará and builds the routing graph. Each step is cached.
set -eu

MAP_URL="${MAP_URL:-https://download.geofabrik.de/south-america/brazil/nordeste-latest.osm.pbf}"
MAPS_DIR="${MAPS_DIR:-/data/maps}"
GRAPHS_DIR="${GRAPHS_DIR:-/data/graphs}"
FORCE_DOWNLOAD="${FORCE_DOWNLOAD:-false}"

region="$MAPS_DIR/nordeste.osm.pbf"
state="$MAPS_DIR/ceara.osm.pbf"

if [ "$FORCE_DOWNLOAD" = "true" ] || [ ! -f "$region" ]; then
	echo "downloading $MAP_URL (about 450 MB)"
	# the address redirects to a dated file, and the checksum belongs to that dated file
	actual_url=$(curl -fsSL -o /dev/null -w '%{url_effective}' -r 0-0 "$MAP_URL")
	curl -fL --retry 3 -o "$region.part" "$actual_url"
	expected=$(curl -fsSL "$actual_url.md5" | cut -d' ' -f1)
	echo "$expected  $region.part" | md5sum -c -
	mv "$region.part" "$region"
fi

if [ ! -f "$state" ] || [ "$region" -nt "$state" ]; then
	echo "cutting out Ceará"
	osmium tags-filter "$region" r/ISO3166-2=BR-CE -f pbf -O -o "$MAPS_DIR/ceara-boundary.osm.pbf"
	osmium extract -p "$MAPS_DIR/ceara-boundary.osm.pbf" "$region" -f pbf -O -o "$state.part"
	mv "$state.part" "$state"
fi

exec /opt/route-maps/bin/route-maps "$state" "$GRAPHS_DIR"
