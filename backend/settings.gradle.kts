plugins {
	id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "sf-route-pathing-backend"

include("libs:route-core")
include("libs:route-repository")
include("libs:route-graph")
include("libs:route-queue:postgres-queue")
include("libs:route-queue:redis-queue")
include("libs:route-solvers:graphhopper-solver")
include("libs:route-solvers:haversine-solver")
include("libs:route-solvers:pgrouting-solver")

include("services:route-app")
include("services:route-maps")

include("tests:route-performance")
