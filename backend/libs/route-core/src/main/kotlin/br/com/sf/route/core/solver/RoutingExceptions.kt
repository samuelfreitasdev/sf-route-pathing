package br.com.sf.route.core.solver

sealed class RoutingException(
	message: String,
) : RuntimeException(message)

class UnknownSolverException(
	name: String,
) : RoutingException("there is no solver named '$name'")

class UnsupportedVehicleException(
	solver: String,
	vehicle: String,
) : RoutingException("solver '$solver' does not support vehicle $vehicle")

class AvoidNotSupportedException(
	solver: String,
) : RoutingException("solver '$solver' cannot avoid areas")

class InvalidAreaException(
	number: Int,
) : RoutingException("area $number is not a valid polygon: its sides must not cross")

class PointOutOfAreaException(
	message: String,
) : RoutingException(message)

class RouteNotFoundException(
	message: String,
) : RoutingException(message)

class RoutingTimeoutException(
	message: String,
) : RoutingException(message)

class SolverUnavailableException(
	solver: String,
) : RoutingException("solver '$solver' cannot answer now")

class OverloadedException : RoutingException("the server is busy computing other routes")
