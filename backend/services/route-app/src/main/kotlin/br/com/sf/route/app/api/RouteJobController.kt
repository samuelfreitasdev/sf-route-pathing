package br.com.sf.route.app.api

import br.com.sf.route.app.config.RouteProperties
import br.com.sf.route.app.security.SOURCE_ATTRIBUTE
import br.com.sf.route.core.RouteService
import br.com.sf.route.core.job.JobService
import br.com.sf.route.core.job.RouteJob
import br.com.sf.route.core.plan.RoutePlanRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.codec.ServerSentEvent
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import java.net.URI
import java.util.UUID
import kotlin.time.toKotlinDuration

@RestController
@RequestMapping("/api/v1/route-jobs")
class RouteJobController(
	private val jobs: JobService,
	private val service: RouteService,
	private val plans: RoutePlanRepository,
	private val requests: RouteRequests,
	private val properties: RouteProperties,
) {
	@PostMapping
	suspend fun submit(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@RequestBody body: RouteRequestDto,
	): ResponseEntity<RouteJobDto> {
		val request = requests.parse(body)
		// refused now, rather than by a worker later
		service.solversFor(request, body.solvers)
		val job = jobs.submit(source, request, body.solvers)
		return ResponseEntity.accepted().location(URI.create("/api/v1/route-jobs/${job.id}")).body(job.toDto())
	}

	@GetMapping("/{id}")
	suspend fun find(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@PathVariable id: UUID,
	): RouteJobDto = job(source, id).toDto()

	/** One event per change of status, until the job ends. A slow reader skips the states in between. */
	@GetMapping("/{id}/events", produces = [MediaType.TEXT_EVENT_STREAM_VALUE])
	suspend fun events(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@PathVariable id: UUID,
	): Flow<ServerSentEvent<RouteJobDto>> {
		var job = job(source, id)
		return flow {
			while (true) {
				emit(ServerSentEvent.builder(job.toDto()).event(job.status.name).build())
				if (job.status.finished) break
				val last = job
				while (job.status == last.status) {
					delay(properties.jobs.eventsPollEvery.toKotlinDuration())
					job = jobs.find(source, id) ?: break
				}
			}
		}
	}

	@DeleteMapping("/{id}")
	suspend fun cancel(
		@RequestAttribute(SOURCE_ATTRIBUTE) source: String,
		@PathVariable id: UUID,
	): ResponseEntity<Unit> =
		when (jobs.cancel(source, id)) {
			null -> throw ResponseStatusException(HttpStatus.NOT_FOUND, "no such job")
			false -> throw ResponseStatusException(HttpStatus.CONFLICT, "the job has already finished")
			true -> ResponseEntity.noContent().build()
		}

	private suspend fun job(
		source: String,
		id: UUID,
	) = jobs.find(source, id) ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "no such job")

	private suspend fun RouteJob.toDto() =
		RouteJobDto(
			id = id,
			status = status,
			attempts = attempts,
			error = error,
			createdAt = createdAt,
			updatedAt = updatedAt,
			routes = planIds.mapNotNull { plans.find(source, it)?.toDto() },
		)
}
