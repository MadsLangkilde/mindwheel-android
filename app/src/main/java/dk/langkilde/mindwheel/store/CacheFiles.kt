package dk.langkilde.mindwheel.store

import dk.langkilde.mindwheel.remote.CacheDisk
import dk.langkilde.mindwheel.remote.ResponseCache
import dk.langkilde.mindwheel.remote.parseJsonObject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * The response cache on disk: one file per Mac instance in the app's own cache folder, sealed with [cipher] like the
 * pairings, written off the main thread. Android may clear it; the phone then simply loads again.
 */
class CacheFiles(private val dir: File, private val cipher: BlobCipher) : CacheDisk {
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "mindwheel-cache").apply { isDaemon = true } }

    override fun load(): Map<String, Map<String, ResponseCache.Entry>> {
        val files = dir.listFiles { f -> f.name.endsWith(".cache") }.orEmpty()
        return files.mapNotNull { f ->
            runCatching {
                val o = parseJsonObject(String(cipher.decrypt(f.readText()) ?: return@runCatching null, Charsets.UTF_8)) ?: return@runCatching null
                val owner = (o["owner"] as? JsonPrimitive)?.content ?: return@runCatching null
                val entries = (o["entries"] as? JsonObject).orEmpty().mapNotNull { (k, v) ->
                    val e = v as? JsonObject ?: return@mapNotNull null
                    val value = e["value"] as? JsonObject ?: return@mapNotNull null
                    k to ResponseCache.Entry(value, (e["at"] as? JsonPrimitive)?.longOrNull ?: 0L, stale = true)
                }.toMap()
                owner to entries
            }.getOrNull()
        }.toMap()
    }

    override fun save(owner: String, entries: Map<String, ResponseCache.Entry>) {
        writer.execute {
            runCatching {
                dir.mkdirs()
                val f = File(dir, name(owner))
                if (entries.isEmpty()) {
                    f.delete()
                    return@runCatching
                }
                val o = buildJsonObject {
                    put("owner", owner)
                    put("entries", JsonObject(entries.mapValues { (_, e) -> buildJsonObject { put("at", e.at); put("value", e.value) } }))
                }
                val tmp = File(dir, name(owner) + ".tmp")
                tmp.writeText(cipher.encrypt(o.toString().toByteArray(Charsets.UTF_8)))
                tmp.renameTo(f)
            }
        }
    }

    private fun name(owner: String): String =
        MessageDigest.getInstance("SHA-256").digest(owner.toByteArray()).take(12).joinToString("") { "%02x".format(it) } + ".cache"
}
