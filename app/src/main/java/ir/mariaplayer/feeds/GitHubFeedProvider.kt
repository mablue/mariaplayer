package ir.mariaplayer.feeds

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder

/**
 * Independent GitHub media repository / folder provider.
 * Uses GitHub Contents API (1-level recursion) with HTML tree scraping fallback.
 */
object GitHubFeedProvider : FeedSourceProvider {

    data class GitHubLocation(
        val owner: String,
        val repo: String,
        val branch: String?,
        val path: String,
    )

    override val sourceType: FeedSourceType = FeedSourceType.GITHUB_MEDIA

    override fun matchesInput(rawInput: String): Boolean {
        val low = rawInput.trim().lowercase()
        return "github.com/" in low || "raw.githubusercontent.com/" in low
    }

    override fun fetch(feedId: String, normalizedUrl: String, fallbackAlbum: String): FeedFetchResult {
        if (normalizedUrl.contains("raw.githubusercontent.com/", ignoreCase = true) &&
            FeedHttpClient.hasAudioExtension(normalizedUrl)
        ) {
            return FeedFetchResult(
                episodes = listOf(
                    FeedEpisode(
                        id = stableFeedTrackId(normalizedUrl),
                        feedId = feedId,
                        title = FeedHttpClient.humanizeFilename(FeedEpisode.extractFilename(normalizedUrl)),
                        album = fallbackAlbum.ifBlank { null },
                        audioUrl = normalizedUrl,
                        mimeType = FeedEpisode.guessMimeFromUrl(normalizedUrl),
                    )
                )
            )
        }
        val loc = parseGitHubTreeUrl(normalizedUrl)
            ?: return WebAudioFeedProvider.parseWebAudioOrM3u(
                feedId,
                FeedHttpClient.safeHttpGet(normalizedUrl).body,
                normalizedUrl,
                fallbackAlbum,
            )

        val episodes = ArrayList<FeedEpisode>()
        val folderLabel = loc.path.substringAfterLast('/').ifBlank { loc.repo }
        val apiBase = buildGitHubContentsApiUrl(loc)
        val apiResp = FeedHttpClient.safeHttpGet(apiBase, accept = "application/vnd.github+json")
        if (apiResp.code in 200..299) {
            collectGitHubApiEntries(
                feedId = feedId,
                jsonBody = apiResp.body,
                owner = loc.owner,
                repo = loc.repo,
                branch = loc.branch ?: "main",
                albumLabel = fallbackAlbum.ifBlank { folderLabel },
                depth = 0,
                out = episodes,
            )
        } else {
            val htmlResp = FeedHttpClient.safeHttpGet(normalizedUrl)
            if (htmlResp.code in 200..299) {
                episodes += parseGitHubTreeHtml(feedId, htmlResp.body, loc, fallbackAlbum.ifBlank { folderLabel })
            } else {
                return FeedFetchResult(emptyList(), error = "GitHub HTTP ${apiResp.code}")
            }
        }
        return FeedFetchResult(
            episodes = episodes,
            title = folderLabel,
            artworkUrl = "https://github.com/${loc.owner}.png?size=200",
            error = if (episodes.isEmpty()) "No audio files in folder" else null,
        )
    }

    fun parseGitHubTreeUrl(rawUrl: String): GitHubLocation? {
        val uri = runCatching { URI(FeedHttpClient.normalizeHttpUrl(rawUrl)) }.getOrNull() ?: return null
        val host = uri.host?.lowercase().orEmpty()
        if (!host.endsWith("github.com")) return null
        val segs = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        if (segs.size < 2) return null
        val owner = segs[0]
        val repo = segs[1].removeSuffix(".git")
        return when {
            segs.size >= 4 && (segs[2] == "tree" || segs[2] == "blob") -> {
                GitHubLocation(owner, repo, segs[3], segs.drop(4).joinToString("/"))
            }
            else -> GitHubLocation(owner, repo, null, "")
        }
    }

    fun parseGitHubTreeHtml(
        feedId: String,
        html: String,
        loc: GitHubLocation,
        albumLabel: String,
    ): List<FeedEpisode> {
        val rx = Regex(
            """href="(/[^"]+/${Regex.escape(loc.repo)}/blob/[^"]+\.(?:mp3|m4a|m4b|aac|ogg|oga|opus|flac|wav))"""",
            RegexOption.IGNORE_CASE,
        )
        val out = ArrayList<FeedEpisode>()
        val seen = HashSet<String>()
        for (m in rx.findAll(html)) {
            val rel = m.groupValues[1]
            val marker = "/blob/"
            val idx = rel.indexOf(marker)
            if (idx < 0) continue
            val prefix = rel.substring(0, idx)
            val after = rel.substring(idx + marker.length)
            val rawUrl = "https://raw.githubusercontent.com$prefix/$after"
            if (!seen.add(rawUrl)) continue
            val fileName = FeedEpisode.extractFilename(rawUrl)
            out += FeedEpisode(
                id = stableFeedTrackId(rawUrl),
                feedId = feedId,
                title = FeedHttpClient.humanizeFilename(fileName),
                artist = loc.owner,
                album = albumLabel,
                audioUrl = rawUrl,
                mimeType = FeedEpisode.guessMimeFromUrl(rawUrl),
                artworkUrl = "https://github.com/${loc.owner}.png?size=200",
            )
            if (out.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
        }
        return out
    }

    private fun buildGitHubContentsApiUrl(loc: GitHubLocation): String {
        val cleanPath = loc.path.trim('/')
            .split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val refQuery = loc.branch?.takeIf { it.isNotBlank() }?.let {
            "?ref=${URLEncoder.encode(it, "UTF-8")}"
        }.orEmpty()
        return if (cleanPath.isEmpty()) {
            "https://api.github.com/repos/${loc.owner}/${loc.repo}/contents$refQuery"
        } else {
            "https://api.github.com/repos/${loc.owner}/${loc.repo}/contents/$cleanPath$refQuery"
        }
    }

    private fun collectGitHubApiEntries(
        feedId: String,
        jsonBody: String,
        owner: String,
        repo: String,
        branch: String,
        albumLabel: String,
        depth: Int,
        out: MutableList<FeedEpisode>,
    ) {
        val trimmed = jsonBody.trimStart()
        val arr = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: return
            trimmed.startsWith("{") -> {
                val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return
                JSONArray().put(obj)
            }
            else -> return
        }
        for (i in 0 until arr.length()) {
            if (out.size >= FeedHttpClient.MAX_EPISODES_PER_FEED) break
            val item = arr.optJSONObject(i) ?: continue
            val type = item.optString("type", "")
            val name = item.optString("name", "")
            val path = item.optString("path", "")
            when (type) {
                "file" -> {
                    val dlUrl = item.optString("download_url", "").takeIf { it.isNotBlank() }
                        ?: "https://raw.githubusercontent.com/$owner/$repo/$branch/$path"
                    if (FeedHttpClient.hasAudioExtension(name) || FeedHttpClient.hasAudioExtension(dlUrl)) {
                        val parentDir = path.substringBeforeLast('/', "").substringAfterLast('/')
                            .ifBlank { albumLabel }
                        out += FeedEpisode(
                            id = stableFeedTrackId(dlUrl),
                            feedId = feedId,
                            title = FeedHttpClient.humanizeFilename(name),
                            artist = owner,
                            album = parentDir,
                            audioUrl = dlUrl,
                            sizeBytes = item.optLong("size", 0L),
                            mimeType = FeedEpisode.guessMimeFromUrl(dlUrl),
                            artworkUrl = "https://github.com/$owner.png?size=200",
                        )
                    } else if ((name.endsWith(".rss", true) || name.endsWith(".xml", true) || name.endsWith(".m3u", true)) && depth == 0) {
                        runCatching {
                            val r = FeedHttpClient.safeHttpGet(dlUrl)
                            if (r.code in 200..299) {
                                val subRes = if (name.endsWith(".m3u", true)) {
                                    WebAudioFeedProvider.parseWebAudioOrM3u(feedId, r.body, dlUrl, albumLabel)
                                } else {
                                    RssFeedProvider.parseRssOrAtom(feedId, r.body)
                                }
                                out += subRes.episodes
                            }
                        }
                    }
                }
                "dir" -> if (depth < 1) {
                    val subApi = item.optString("url", "")
                    if (subApi.isNotBlank()) {
                        runCatching {
                            val subResp = FeedHttpClient.safeHttpGet(subApi, accept = "application/vnd.github+json")
                            if (subResp.code in 200..299) {
                                collectGitHubApiEntries(
                                    feedId = feedId,
                                    jsonBody = subResp.body,
                                    owner = owner,
                                    repo = repo,
                                    branch = branch,
                                    albumLabel = name.ifBlank { albumLabel },
                                    depth = depth + 1,
                                    out = out,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
