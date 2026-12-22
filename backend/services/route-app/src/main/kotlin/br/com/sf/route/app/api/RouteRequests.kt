package br.com.sf.route.app.api

import br.com.sf.route.app.config.RouteProperties
import br.com.sf.route.core.model.RouteRequest
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException

/** Turns the JSON body into a domain request, with the same limits for both ways of calling. */
@Component
class RouteRequests(
	private val properties: RouteProperties,
) {
	fun parse(body: RouteRequestDto): RouteRequest {
		if (body.points.size > properties.limits.maxPoints) {
			throw ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "at most ${properties.limits.maxPoints} points per route")
		}
		return try {
			body.toDomain()
		} catch (e: IllegalArgumentException) {
			throw ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.message)
		}
	}
}
