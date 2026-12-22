package br.com.sf.route.graph

import com.graphhopper.GraphHopper
import io.github.oshai.kotlinlogging.KotlinLogging
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest

private val logger = KotlinLogging.logger {}
private const val CURRENT = "current"

/**
 * Graphs live in `<directory>/<key>/`, and the file `current` names the one in use. A build happens in a temporary
 * folder and is renamed only when it succeeds, so a half-built graph is never read.
 */
class GraphCache(
	private val directory: File,
) {
	fun current(): File? =
		directory
			.resolve(CURRENT)
			.takeIf { it.isFile }
			?.let { directory.resolve(it.readText().trim()) }
			?.takeIf { it.isDirectory }

	/** Returns the graph for [osmFile], building it only if nothing matches its key yet. */
	fun build(
		osmFile: File,
		speedAdjustmentsVersion: String = "none",
		minNetworkSize: Int = 200,
	): File {
		require(osmFile.isFile) { "map file not found: $osmFile" }
		val key = key(osmFile, speedAdjustmentsVersion, minNetworkSize)
		val target = directory.resolve(key)
		if (target.isDirectory) {
			logger.info { "graph $key already built" }
		} else {
			logger.info { "building graph $key from $osmFile" }
			import(osmFile, target, minNetworkSize)
		}
		publish(key)
		return target
	}

	private fun import(
		osmFile: File,
		target: File,
		minNetworkSize: Int,
	) {
		val temporary = directory.resolve("${target.name}.tmp")
		temporary.deleteRecursively()
		directory.mkdirs()
		val hopper = GraphDefinition.configure(GraphHopper(), temporary.absolutePath)
		hopper.osmFile = osmFile.absolutePath
		hopper.setMinNetworkSize(minNetworkSize)
		try {
			hopper.importOrLoad()
		} finally {
			hopper.close()
		}
		Files.move(temporary.toPath(), target.toPath(), ATOMIC_MOVE)
	}

	private fun publish(key: String) {
		val temporary = directory.resolve("$CURRENT.tmp")
		temporary.writeText(key)
		Files.move(temporary.toPath(), directory.resolve(CURRENT).toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
	}

	private fun key(
		osmFile: File,
		speedAdjustmentsVersion: String,
		minNetworkSize: Int,
	): String {
		val digest = MessageDigest.getInstance("SHA-256")
		digest.update("${GraphDefinition.fingerprint()}|$speedAdjustmentsVersion|$minNetworkSize|".toByteArray())
		osmFile.inputStream().use { input ->
			val buffer = ByteArray(1 shl 16)
			generateSequence { input.read(buffer) }.takeWhile { it >= 0 }.forEach { digest.update(buffer, 0, it) }
		}
		return digest.digest().take(8).joinToString("") { "%02x".format(it) }
	}
}
