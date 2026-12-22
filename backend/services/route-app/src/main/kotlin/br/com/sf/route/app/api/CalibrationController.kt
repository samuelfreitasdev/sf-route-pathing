package br.com.sf.route.app.api

import br.com.sf.route.core.speed.Calibration
import br.com.sf.route.core.speed.CalibrationService
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

data class CalibrationsDto(
	val calibrations: List<Calibration>,
)

/** Learned speeds change the routes of everyone, not only of the caller. */
@RestController
@RequestMapping("/api/v1/calibrations")
class CalibrationController(
	private val service: CalibrationService,
	@Value("\${route.calibration.min-samples:2}") private val minSamples: Int,
) {
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	suspend fun publish(
		@RequestParam(required = false) minSamples: Int?,
	): Calibration {
		val needed = minSamples ?: this.minSamples
		if (needed < 1) throw ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "minSamples must be at least 1")
		return service.publish(needed)
	}

	/** Newest first; the first one is in use. */
	@GetMapping
	suspend fun list(): CalibrationsDto = CalibrationsDto(service.versions())

	@DeleteMapping("/{version}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	suspend fun delete(
		@PathVariable version: Int,
	) {
		if (!service.delete(version)) throw ResponseStatusException(HttpStatus.NOT_FOUND, "no such calibration")
	}
}
