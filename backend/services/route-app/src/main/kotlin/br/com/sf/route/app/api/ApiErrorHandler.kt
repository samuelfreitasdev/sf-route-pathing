package br.com.sf.route.app.api

import br.com.sf.route.app.tracks.TrackFileException
import br.com.sf.route.core.solver.OverloadedException
import br.com.sf.route.core.solver.RoutingException
import br.com.sf.route.core.solver.RoutingTimeoutException
import br.com.sf.route.core.solver.SolverUnavailableException
import br.com.sf.route.core.speed.NothingToCalibrateException
import br.com.sf.route.core.track.TrackClosedException
import br.com.sf.route.core.track.TrackTooLongException
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.core.instrument.MeterRegistry
import org.jooq.exception.DataAccessException
import org.springframework.core.io.buffer.DataBufferLimitException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.reactive.result.method.annotation.ResponseEntityExceptionHandler
import org.springframework.web.server.ServerWebExchange
import org.springframework.web.server.ServerWebInputException
import reactor.core.publisher.Mono

private val log = KotlinLogging.logger {}

/** Every error leaves as Problem Details (RFC 9457). Spring's own errors come from the parent class. */
@RestControllerAdvice
class ApiErrorHandler(
	private val registry: MeterRegistry,
) : ResponseEntityExceptionHandler() {
	@ExceptionHandler(RoutingException::class)
	fun routing(error: RoutingException): ResponseEntity<ProblemDetail> {
		val status =
			when (error) {
				is OverloadedException -> HttpStatus.TOO_MANY_REQUESTS
				is RoutingTimeoutException, is SolverUnavailableException -> HttpStatus.SERVICE_UNAVAILABLE
				else -> HttpStatus.UNPROCESSABLE_CONTENT
			}
		val response = ResponseEntity.status(status)
		if (error is OverloadedException || error is RoutingTimeoutException) {
			response.header(HttpHeaders.RETRY_AFTER, "1")
		}
		if (error is OverloadedException) registry.counter("route.rejected", "reason", "overload").increment()
		return response.body(ProblemDetail.forStatusAndDetail(status, error.message))
	}

	@ExceptionHandler(NothingToCalibrateException::class)
	fun nothing(error: NothingToCalibrateException): ProblemDetail =
		ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, error.message)

	@ExceptionHandler(TrackClosedException::class)
	fun closed(error: TrackClosedException): ProblemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, error.message)

	@ExceptionHandler(TrackTooLongException::class)
	fun tooLong(error: TrackTooLongException): ProblemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, error.message)

	@ExceptionHandler(TrackFileException::class)
	fun badFile(error: TrackFileException): ProblemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, error.message)

	@ExceptionHandler(DataAccessException::class)
	fun database(error: DataAccessException): ResponseEntity<ProblemDetail> {
		// only the kind of failure: the message may quote values, which can be coordinates
		log.error { "database failure: ${error.javaClass.simpleName} ${error.sqlState()}" }
		return ResponseEntity
			.status(HttpStatus.SERVICE_UNAVAILABLE)
			.header(HttpHeaders.RETRY_AFTER, "5")
			.body(ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "the database is not available"))
	}

	@ExceptionHandler(DataBufferLimitException::class)
	fun tooLarge(): ProblemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, "request body is too large")

	override fun handleServerWebInputException(
		ex: ServerWebInputException,
		headers: HttpHeaders,
		status: HttpStatusCode,
		exchange: ServerWebExchange,
	): Mono<ResponseEntity<Any>> {
		val tooLarge = generateSequence<Throwable>(ex) { it.cause }.any { it is DataBufferLimitException }
		val actual = if (tooLarge) HttpStatus.CONTENT_TOO_LARGE else HttpStatus.BAD_REQUEST
		val detail = if (tooLarge) "request body is too large" else "malformed request"
		return Mono.just(ResponseEntity.status(actual).body(ProblemDetail.forStatusAndDetail(actual, detail)))
	}
}
