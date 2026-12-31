package local.wetype.couiglass

import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** A manual, read-only check of this module's public releases. */
internal data class ModuleRelease(val version: String, val pageUrl: String, val apkUrl: String?) {
    fun newerThan(installed: String): Boolean {
        val release = stable.matchEntire(version) ?: return false
        val current = local.matchEntire(installed) ?: return false
        for (i in 1..3) {
            val next = release.groupValues[i].toIntOrNull() ?: return false
            val previous = current.groupValues[i].toIntOrNull() ?: return false
            if (next != previous) return next > previous
        }
        // A final release supersedes its own beta, with or without the historical space.
        return current.groups[4] != null
    }

    companion object {
        private const val REPO = "qttkx213/WeType-COUI"
        private const val RELEASES = "https://github.com/$REPO/releases"
        private const val MAX_BYTES = 512 * 1024
        private const val PART = "(0|[1-9][0-9]{0,8})"
        private val stable = Regex("""$PART\.$PART\.$PART""")
        private val local = Regex("""${stable.pattern}(?: ?beta([1-9][0-9]{0,8}))?""")

        // Reconstruct both URLs from a validated tag; release descriptions are never links.
        internal fun verified(tag: String, page: String, draft: Boolean, prerelease: Boolean,
            assets: Sequence<Pair<String, String>>): ModuleRelease? {
            if (draft || prerelease || !tag.startsWith('v')) return null
            val version = tag.substring(1)
            if (!stable.matches(version) || page != "$RELEASES/tag/$tag") return null
            val name = "WeType-COUI-$version.apk"
            val download = "$RELEASES/download/$tag/$name"
            return ModuleRelease(version, page,
                download.takeIf { assets.any { (file, url) -> file == name && url == download } })
        }

        // Enforce the limit on the actual (possibly decompressed or chunked) response.
        internal fun readBody(input: InputStream): String {
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (bytes.size() + count > MAX_BYTES) throw IOException("Release response too large")
                bytes.write(buffer, 0, count)
            }
            return bytes.toString("UTF-8")
        }

        /** Blocking, called on the settings screen's IO dispatcher. */
        @Throws(IOException::class)
        fun latest(): ModuleRelease {
            val request = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
            try {
                request.connectTimeout = 8_000
                request.readTimeout = 8_000
                request.instanceFollowRedirects = false
                request.useCaches = false
                request.setRequestProperty("Accept", "application/vnd.github+json")
                request.setRequestProperty("User-Agent", "WeType-COUI")
                val status = request.responseCode
                if (status != HttpURLConnection.HTTP_OK) throw IOException("GitHub HTTP $status")
                val release = JSONObject(request.inputStream.use(::readBody))
                val files = release.optJSONArray("assets")
                val uploaded = sequence<Pair<String, String>> {
                    if (files != null) for (i in 0 until files.length()) {
                        val asset = files.optJSONObject(i) ?: continue
                        if (asset.optString("state") == "uploaded")
                            yield(asset.optString("name").orEmpty() to asset.optString("browser_download_url").orEmpty())
                    }
                }
                return verified(release.getString("tag_name"), release.getString("html_url"),
                    release.getBoolean("draft"), release.getBoolean("prerelease"), uploaded)
                    ?: throw IOException("Unexpected release metadata")
            } catch (error: JSONException) {
                throw IOException("Invalid release response", error)
            } finally {
                request.disconnect()
            }
        }
    }
}
