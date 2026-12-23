package com.dizibal.app.adblock

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Loads the bundled seed list and downloads / caches public filter lists.
 *
 * Only domain-level rules are kept (see [AdBlocker.parseRules]). Filter list files are
 * stored in the app's private files directory and parsed once at startup or after an
 * in-app update. They are never downloaded on page loads.
 */
class FilterRepository(private val context: Context) {

    data class Source(val name: String, val fileName: String, val url: String, val license: String)

    private val filterDir: File
        get() = File(context.filesDir, "filters").also { if (!it.exists()) it.mkdirs() }

    val sources = listOf(
        Source(
            name = "EasyList",
            fileName = "easylist.txt",
            url = "https://easylist.to/easylist/easylist.txt",
            license = "CC BY-SA 3.0 / GPLv3 (dual)"
        ),
        Source(
            name = "EasyPrivacy",
            fileName = "easyprivacy.txt",
            url = "https://easylist.to/easylist/easyprivacy.txt",
            license = "CC BY-SA 3.0 / GPLv3 (dual)"
        ),
        Source(
            name = "Peter Lowe's Ad Server list",
            fileName = "peterlowes.txt",
            url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
            license = "CC BY-SA 4.0"
        )
    )

    /** Loads only the small bundled seed list. Fast enough for the app start path. */
    fun loadSeed(blocker: AdBlocker) {
        try {
            val parsed = readAsset("filters/seed.txt")?.let { AdBlocker.parseRules(it) }
            if (parsed != null) blocker.setRules(parsed.block, parsed.allow)
        } catch (_: Throwable) {
            // Keep whatever rules exist; the app must still load.
        }
    }

    /** Loads seed + cached lists into the blocker. Blocking must never crash the app. */
    fun loadAll(blocker: AdBlocker) {
        try {
            val block = HashSet<String>(16384)
            val allow = HashSet<String>(256)
            readAsset("filters/seed.txt")?.let { text ->
                val parsed = AdBlocker.parseRules(text)
                block.addAll(parsed.block)
                allow.addAll(parsed.allow)
            }
            val stamp = buildStamp()
            val cache = File(filterDir, MERGED_CACHE)
            if (stamp.isNotEmpty() && readMergedCache(cache, stamp, block, allow)) {
                blocker.setRules(block, allow)
                return
            }
            for (source in sources) {
                val file = File(filterDir, source.fileName)
                if (!file.exists() || file.length() == 0L) continue
                try {
                    val parsed = AdBlocker.parseRules(file.readText())
                    block.addAll(parsed.block)
                    allow.addAll(parsed.allow)
                } catch (_: Throwable) {
                    // Ignore a broken cache file; seed and other lists still work.
                }
            }
            blocker.setRules(block, allow)
            if (stamp.isNotEmpty()) writeMergedCache(cache, stamp, block, allow)
        } catch (_: Throwable) {
            // Keep whatever rules exist; the app must still load.
        }
    }

    /** Identifies the downloaded filter files by name, size and modification time. */
    private fun buildStamp(): String {
        val sb = StringBuilder()
        var any = false
        for (source in sources) {
            val file = File(filterDir, source.fileName)
            if (!file.exists() || file.length() == 0L) continue
            any = true
            sb.append(source.fileName).append(':').append(file.length())
                .append(':').append(file.lastModified()).append('|')
        }
        return if (any) sb.toString() else ""
    }

    /** Reads the pre-parsed rule cache when its stamp matches the current filter files. */
    private fun readMergedCache(cache: File, stamp: String, block: MutableSet<String>, allow: MutableSet<String>): Boolean {
        if (!cache.exists() || cache.length() == 0L) return false
        return try {
            cache.bufferedReader(Charsets.UTF_8).use { reader ->
                if (reader.readLine() != "#" + stamp) return false
                var line = reader.readLine()
                while (line != null) {
                    if (line.isNotEmpty()) {
                        val sep = line.indexOf('\t')
                        if (sep == 1) {
                            if (line[0] == 'B') block.add(line.substring(2))
                            else if (line[0] == 'A') allow.add(line.substring(2))
                        }
                    }
                    line = reader.readLine()
                }
                true
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun writeMergedCache(cache: File, stamp: String, block: Set<String>, allow: Set<String>) {
        try {
            val tmp = File(filterDir, MERGED_CACHE + ".tmp")
            tmp.bufferedWriter(Charsets.UTF_8).use { w ->
                w.write("#")
                w.write(stamp)
                w.write("\n")
                for (h in block) {
                    w.write("B\t")
                    w.write(h)
                    w.write("\n")
                }
                for (h in allow) {
                    w.write("A\t")
                    w.write(h)
                    w.write("\n")
                }
            }
            if (cache.exists()) cache.delete()
            if (!tmp.renameTo(cache)) {
                cache.writeText(tmp.readText())
                tmp.delete()
            }
        } catch (_: Throwable) {
            // Cache is an optimization only.
        }
    }

    /** Downloads all sources, saves them and rebuilds the in-memory rule set. */
    suspend fun update(blocker: AdBlocker): Boolean = withContext(Dispatchers.IO) {
        var anySuccess = false
        for (source in sources) {
            try {
                val text = download(source.url)
                if (text.length < 100) continue
                val tmp = File(filterDir, source.fileName + ".tmp")
                tmp.writeText(text)
                val dest = File(filterDir, source.fileName)
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    dest.writeText(text)
                    tmp.delete()
                }
                anySuccess = true
            } catch (_: Throwable) {
                // Keep the previous cached copy for this source.
            }
        }
        if (anySuccess) {
            loadAll(blocker)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_LAST_UPDATE, System.currentTimeMillis())
                .apply()
        }
        anySuccess
    }

    fun lastUpdateMillis(): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST_UPDATE, 0L)

    private fun download(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "DiziBal/1.0.2 (Android WebView app)")
            setRequestProperty("Accept", "text/plain,*/*")
        }
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            val maxBytes = 12 * 1024 * 1024
            val out = StringBuilder(256 * 1024)
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buf = CharArray(8192)
                var total = 0
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) break
                    out.append(buf, 0, n)
                }
            }
            return out.toString()
        } finally {
            conn.disconnect()
        }
    }

    private fun readAsset(path: String): String? = try {
        context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Throwable) {
        null
    }

    companion object {
        private const val PREFS = "dizibal_filters"
        private const val KEY_LAST_UPDATE = "last_update"
        private const val MERGED_CACHE = "merged.cache"
    }
}
