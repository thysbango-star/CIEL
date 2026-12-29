package dev.ciel.skills.builtin

import dev.ciel.ai.ToolSpec
import dev.ciel.core.http.HttpRequest
import dev.ciel.core.http.HttpTransport
import dev.ciel.core.json.Json
import dev.ciel.core.json.JsonObject
import dev.ciel.skills.Schema
import dev.ciel.skills.Skill
import dev.ciel.skills.SkillContext
import dev.ciel.skills.ToolOutcome
import dev.ciel.skills.int
import dev.ciel.skills.reqStr
import dev.ciel.skills.str
import java.net.URLEncoder

/** Opens media in the user's apps (Spotify, YouTube) and sends play/pause/next keys. */
interface MediaLauncher {
    /** Opens [appUri] (e.g. spotify:track:…) in its app, or [webUrl] if the app isn't there. */
    suspend fun open(appUri: String?, webUrl: String): Boolean
    suspend fun control(action: MediaAction): Boolean
    fun hasSpotifyApp(): Boolean = true
}

enum class MediaAction { PLAY_PAUSE, NEXT, PREVIOUS }

data class Track(val name: String, val artists: String, val uri: String, val url: String, val album: String? = null)
data class Playlist(val name: String, val owner: String, val uri: String, val url: String, val tracks: Int?)

/**
 * Spotify catalogue search with the user's own Spotify developer app (client ID + secret,
 * client-credentials flow: no Spotify login, nothing about the user is read). The key is sent only
 * to accounts.spotify.com; searches go only to api.spotify.com.
 */
class SpotifyClient(private val http: HttpTransport, private val credentials: () -> Pair<String, String>?, private val clock: () -> Long = System::currentTimeMillis) {
    private var token: String? = null
    private var expires = 0L

    val configured: Boolean get() = credentials() != null

    private suspend fun accessToken(): String {
        token?.let { if (clock() < expires - 60_000) return it }
        val (id, secret) = credentials() ?: throw IllegalStateException("Spotify isn't connected.")
        val basic = java.util.Base64.getEncoder().encodeToString("$id:$secret".toByteArray())
        val res = http.execute(HttpRequest("https://accounts.spotify.com/api/token",
            headers = mapOf("Authorization" to "Basic $basic", "Content-Type" to "application/x-www-form-urlencoded"), body = "grant_type=client_credentials"))
        if (res.code == 400 || res.code == 401) throw IllegalStateException("Spotify rejected the client ID or secret. Check them in Connect → Music & videos.")
        if (!res.isSuccess) throw IllegalStateException("Spotify answered ${res.code}.")
        val o = Json.parseOrNull(res.body) ?: throw IllegalStateException("Spotify's answer was unreadable.")
        token = o["access_token"]?.string ?: throw IllegalStateException("Spotify gave no access token.")
        expires = clock() + (o["expires_in"]?.long ?: 3600L) * 1000L
        return token!!
    }

    private suspend fun search(q: String, type: String, limit: Int): dev.ciel.core.json.JsonValue? {
        val url = "https://api.spotify.com/v1/search?q=${enc(q)}&type=$type&limit=${limit.coerceIn(1, 20)}"
        val res = http.execute(HttpRequest(url, method = "GET", headers = mapOf("Authorization" to "Bearer ${accessToken()}")))
        if (res.code == 401) { token = null; throw IllegalStateException("Spotify's session expired; try again.") }
        if (!res.isSuccess) throw IllegalStateException("Spotify search failed (${res.code}).")
        return Json.parseOrNull(res.body)
    }

    suspend fun tracks(q: String, limit: Int = 10): List<Track> =
        search(q, "track", limit)?.get("tracks")?.get("items")?.array.orEmpty().mapNotNull { t ->
            Track(t["name"]?.string ?: return@mapNotNull null, t["artists"]?.array.orEmpty().mapNotNull { it["name"]?.string }.joinToString(", "),
                t["uri"]?.string ?: return@mapNotNull null, t["external_urls"]?.get("spotify")?.string ?: "", t["album"]?.get("name")?.string)
        }

    suspend fun playlists(q: String, limit: Int = 5): List<Playlist> =
        search(q, "playlist", limit)?.get("playlists")?.get("items")?.array.orEmpty().mapNotNull { p ->
            if (p.toString() == "null") return@mapNotNull null
            Playlist(p["name"]?.string ?: return@mapNotNull null, p["owner"]?.get("display_name")?.string ?: "", p["uri"]?.string ?: return@mapNotNull null,
                p["external_urls"]?.get("spotify")?.string ?: "", p["tracks"]?.get("total")?.int)
        }
}

data class Video(val id: String, val title: String, val channel: String) { val url get() = "https://www.youtube.com/watch?v=$id" }

/** YouTube search with the user's own YouTube Data API key (sent only to googleapis.com). */
class YouTubeClient(private val http: HttpTransport, private val key: () -> String?) {
    val configured: Boolean get() = !key().isNullOrBlank()

    suspend fun search(q: String, limit: Int = 8, longVideos: Boolean? = null): List<Video> {
        val k = key() ?: throw IllegalStateException("YouTube isn't connected.")
        val duration = when (longVideos) { true -> "&videoDuration=long"; false -> "&videoDuration=short"; null -> "" }
        val res = http.execute(HttpRequest("https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&safeSearch=moderate&maxResults=${limit.coerceIn(1, 25)}&q=${enc(q)}$duration&key=${enc(k)}", method = "GET"))
        if (res.code == 400 || res.code == 403) throw IllegalStateException("YouTube refused the API key (${Json.parseOrNull(res.body)?.get("error")?.get("message")?.string?.take(120) ?: res.code}). Check it in Connect → Music & videos.")
        if (!res.isSuccess) throw IllegalStateException("YouTube search failed (${res.code}).")
        return Json.parseOrNull(res.body)?.get("items")?.array.orEmpty().mapNotNull { v ->
            Video(v["id"]?.get("videoId")?.string ?: return@mapNotNull null, unescape(v["snippet"]?.get("title")?.string ?: ""), unescape(v["snippet"]?.get("channelTitle")?.string ?: ""))
        }
    }

    companion object {
        fun unescape(s: String) = s.replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
        /** Video id from a YouTube link or a bare id. */
        fun idFrom(s: String): String? {
            val t = s.trim()
            Regex("(?:v=|youtu\\.be/|shorts/|embed/)([A-Za-z0-9_-]{11})").find(t)?.let { return it.groupValues[1] }
            return t.takeIf { Regex("^[A-Za-z0-9_-]{11}$").matches(it) }
        }
    }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

/**
 * Music with Spotify: Ciel picks songs (from the user's taste in memory and the request), finds
 * the real tracks, and opens them in Spotify. Without a Spotify key she opens Spotify's search.
 */
class MusicSkill(private val spotify: SpotifyClient, private val launcher: MediaLauncher) : Skill {
    override val id = "music"
    override val displayName = "Music (Spotify)"
    override val description = "Find and play songs and playlists on Spotify; play/pause/skip."
    override val tools = listOf(
        ToolSpec("play_song", "Play a specific song on Spotify. Use 'Artist - Title' when you know it. When choosing for the user, pick songs that fit their taste (from memory) and the mood they asked for.",
            Schema.obj(listOf("query"), "query" to Schema.str("e.g. 'Daft Punk - Digital Love'"))),
        ToolSpec("find_songs", "Find real songs on Spotify for a genre, mood or artist, to suggest or choose from. Returns titles and artists.",
            Schema.obj(listOf("query"), "query" to Schema.str("e.g. 'lofi hip hop', 'upbeat k-pop', 'genre:jazz'"), "count" to Schema.int("1–20, default 8"))),
        ToolSpec("play_playlist", "Find a playlist for a genre or mood on Spotify and open it.",
            Schema.obj(listOf("query"), "query" to Schema.str("e.g. 'chill gaming', 'workout rock'"))),
        ToolSpec("media_control", "Play/pause, next or previous track in whatever is playing (Spotify, YouTube…).",
            Schema.obj(listOf("action"), "action" to Schema.str("play_pause, next or previous", listOf("play_pause", "next", "previous")))),
    )

    override suspend fun invoke(tool: String, args: JsonObject, ctx: SkillContext): ToolOutcome {
        if (tool == "media_control") {
            val a = when (args.reqStr("action")) { "next" -> MediaAction.NEXT; "previous" -> MediaAction.PREVIOUS; else -> MediaAction.PLAY_PAUSE }
            return if (launcher.control(a)) ToolOutcome.ok("Sent ${a.name.lowercase().replace('_', '/')} to the media player.") else ToolOutcome.fail("Couldn't reach the media player.")
        }
        val q = args.reqStr("query").take(200)
        if (!spotify.configured) {
            if (tool == "find_songs") return ToolOutcome.fail("Finding exact songs needs Spotify connected (Connect → Music & videos). Suggest songs from your own knowledge instead, and say they're unverified.")
            val ok = launcher.open("spotify:search:${enc(q).replace("+", "%20")}", "https://open.spotify.com/search/${enc(q).replace("+", "%20")}")
            return if (ok) ToolOutcome.ok("Opened Spotify's search for \"$q\" — the user taps the result to play it (connect Spotify in Connect → Music & videos to open the exact song).")
            else ToolOutcome.fail("Couldn't open Spotify.")
        }
        return try {
            when (tool) {
                "play_song" -> {
                    val t = spotify.tracks(q, 5).firstOrNull() ?: return ToolOutcome.fail("Spotify found no song for \"$q\".")
                    if (launcher.open(t.uri, t.url)) ToolOutcome.ok("Opened \"${t.name}\" by ${t.artists} in Spotify. (Spotify decides whether it starts playing right away.)", verified = true)
                    else ToolOutcome.fail("Found \"${t.name}\" but couldn't open Spotify.")
                }
                "find_songs" -> {
                    val list = spotify.tracks(q, (args.int("count") ?: 8).coerceIn(1, 20))
                    ToolOutcome.external(if (list.isEmpty()) "No songs found for \"$q\"." else list.joinToString("\n") { "${it.artists} — ${it.name}" + (it.album?.let { a -> " ($a)" } ?: "") }, "Spotify")
                }
                "play_playlist" -> {
                    val p = spotify.playlists(q, 5).firstOrNull() ?: return ToolOutcome.fail("No playlist found for \"$q\".")
                    if (launcher.open(p.uri, p.url)) ToolOutcome.ok("Opened the playlist \"${p.name}\" by ${p.owner}" + (p.tracks?.let { " ($it songs)" } ?: "") + " in Spotify.", verified = true)
                    else ToolOutcome.fail("Found a playlist but couldn't open Spotify.")
                }
                else -> ToolOutcome.fail("Unknown tool $tool")
            }
        } catch (e: IllegalStateException) { ToolOutcome.fail(e.message ?: "Spotify failed.") }
    }
}

/** Videos on YouTube: find videos in a genre or topic, and play one. */
class VideoSkill(private val youtube: YouTubeClient, private val launcher: MediaLauncher) : Skill {
    override val id = "videos"
    override val displayName = "Videos (YouTube)"
    override val description = "Find YouTube videos by genre or topic and play them."
    override val tools = listOf(
        ToolSpec("find_videos", "Find YouTube videos for a genre, topic or creator. Returns titles, channels and ids.",
            Schema.obj(listOf("query"), "query" to Schema.str("e.g. 'cozy minecraft builds', 'synthwave mix', 'cookie run kingdom guide'"),
                "count" to Schema.int("1–15, default 6"), "length" to Schema.str("any, short (<4 min) or long (>20 min)", listOf("any", "short", "long")))),
        ToolSpec("play_video", "Play a YouTube video: give a video id/link from find_videos, or a search to play the top result.",
            Schema.obj(listOf("video"), "video" to Schema.str("Video id, YouTube link, or what to search for"))),
    )

    override suspend fun invoke(tool: String, args: JsonObject, ctx: SkillContext): ToolOutcome {
        return try {
            when (tool) {
                "find_videos" -> {
                    val q = args.reqStr("query").take(200)
                    if (!youtube.configured) {
                        val ok = launcher.open(null, "https://www.youtube.com/results?search_query=${enc(q)}")
                        return if (ok) ToolOutcome.ok("Opened YouTube's search for \"$q\" for the user to browse (connect a YouTube key in Connect → Music & videos for Ciel to pick videos herself).")
                        else ToolOutcome.fail("Couldn't open YouTube.")
                    }
                    val long = when (args.str("length")) { "long" -> true; "short" -> false; else -> null }
                    val list = youtube.search(q, (args.int("count") ?: 6).coerceIn(1, 15), long)
                    ToolOutcome.external(if (list.isEmpty()) "No videos found for \"$q\"." else list.joinToString("\n") { "[${it.id}] ${it.title} — ${it.channel}" }, "YouTube")
                }
                "play_video" -> {
                    val v = args.reqStr("video")
                    val id = YouTubeClient.idFrom(v) ?: if (youtube.configured) youtube.search(v, 1).firstOrNull()?.id else null
                    if (id == null) {
                        val ok = launcher.open(null, "https://www.youtube.com/results?search_query=${enc(v)}")
                        return if (ok) ToolOutcome.ok("Opened YouTube's search for \"$v\"; the user picks the video.") else ToolOutcome.fail("Couldn't open YouTube.")
                    }
                    val url = "https://www.youtube.com/watch?v=$id"
                    if (launcher.open("vnd.youtube:$id", url)) ToolOutcome.ok("Opened the video in YouTube: $url", verified = true) else ToolOutcome.fail("Couldn't open YouTube.")
                }
                else -> ToolOutcome.fail("Unknown tool $tool")
            }
        } catch (e: IllegalStateException) { ToolOutcome.fail(e.message ?: "YouTube failed.") }
    }
}
