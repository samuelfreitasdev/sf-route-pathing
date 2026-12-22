package br.com.sf.route.core.plan

import br.com.sf.route.core.model.Route
import br.com.sf.route.core.model.RouteRequest
import java.time.Instant
import java.util.UUID

/** A computed route that was kept: what was asked, which solver answered, and what it answered. */
data class RoutePlan(
	val id: UUID,
	val source: String,
	val solver: String,
	val request: RouteRequest,
	val route: Route,
	val createdAt: Instant,
)

interface RoutePlanRepository {
	suspend fun save(plan: RoutePlan)

	suspend fun find(
		source: String,
		id: UUID,
	): RoutePlan?

	/** Newest first, only the plans of [source] older than [before]. */
	suspend fun list(
		source: String,
		before: Instant?,
		limit: Int,
	): List<RoutePlan>
}
