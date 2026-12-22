package br.com.sf.route.core.solver

import java.util.ServiceLoader

/** Discovered with [ServiceLoader]. Returns null when the settings the solver needs are absent. */
interface SolverProvider {
	fun create(settings: Map<String, String>): Solver?

	companion object {
		fun loadSolvers(settings: Map<String, String>): Map<String, Solver> =
			ServiceLoader
				.load(SolverProvider::class.java)
				.mapNotNull { it.create(settings) }
				.associateBy { it.name }
	}
}
