package br.com.sf.route.app.api

import br.com.sf.route.app.security.SOURCE_ATTRIBUTE
import br.com.sf.route.core.RouteService
import br.com.sf.route.core.plan.RoutePlan
import br.com.sf.route.core.plan.RoutePlanRepository
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.util.UUID

@RestController
@RequestMapping("/api/v1")
class RouteController(
	private val service: RouteService,
	private val plans: RoutePlanRepository,
	private val requests: RouteRequests,
) {
	@PostMapping("/routes")
	suspend fun calculate(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@RequestBody body: RouteRequestDto,
	): RoutesDto {
		val request = requests.parse(body)
		val solved = service.calculate(request, body.solvers)
		val kept = solved.map { RoutePlan(UUID.randomUUID(), source, it.solver, request, it.route, Instant.now()) }
		kept.forEach { plans.save(it) }
		return RoutesDto(kept.map { it.toDto() })
	}

	@GetMapping("/routes")
	suspend fun list(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@RequestParam(required = false) before: Instant?,
		@RequestParam(defaultValue = "20") limit: Int,
	): RoutesDto = RoutesDto(plans.list(source, before, limit.coerceIn(1, 100)).map { it.toDto() })

	@GetMapping("/routes/{id}")
	suspend fun find(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@PathVariable id: UUID,
	): SolvedRouteDto = plans.find(source, id)?.toDto() ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "no such route")

	@GetMapping("/solvers")
	suspend fun solvers(): List<SolverDto> =
		service.solvers.values
			.sortedBy { it.name }
			.map { solver -> SolverDto(solver.name, solver.vehicles.map { it.name.lowercase() }.sorted(), solver.avoidsAreas) }
}
