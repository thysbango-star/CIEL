package dev.ciel.testing

import dev.ciel.comms.BoardItem
import dev.ciel.comms.DiscordBoardSkill
import dev.ciel.comms.DiscordNotification
import dev.ciel.comms.InMemoryBoardStore
import dev.ciel.comms.MentionDetector
import dev.ciel.comms.MentionSettings
import dev.ciel.comms.RequestBoard
import dev.ciel.comms.RequestKind
import dev.ciel.comms.RequestStatus
import dev.ciel.core.http.HttpResponse
import dev.ciel.core.json.json
import dev.ciel.skills.SkillContext
import dev.ciel.skills.builtin.MediaAction
import dev.ciel.skills.builtin.MediaLauncher
import dev.ciel.skills.builtin.MusicSkill
import dev.ciel.skills.builtin.SpotifyClient
import dev.ciel.skills.builtin.VideoSkill
import dev.ciel.skills.builtin.YouTubeClient
import dev.ciel.task.ConfirmationGate
import dev.ciel.task.EmergencyStop
import dev.ciel.task.TaskManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

private fun mctx(confirm: ConfirmationGate = ConfirmationGate { true }) =
    SkillContext(null, TaskManager(CoroutineScope(Dispatchers.Default), EmergencyStop()), confirm, { true }, generation = 0)

private class FakeLauncher : MediaLauncher {
    val opened = mutableListOf<Pair<String?, String>>(); val controls = mutableListOf<MediaAction>()
    override suspend fun open(appUri: String?, webUrl: String): Boolean { opened += appUri to webUrl; return true }
    override suspend fun control(action: MediaAction): Boolean { controls += action; return true }
}

fun mediaTests() = T.suite("discord & media") {
    val me = MentionSettings(names = listOf("thysbango", "Simon"))

    T.test("discord: @mentions of my names are collected, others ignored; sender and place parsed") {
        val n = DiscordNotification("Gaming Club #general", "Sam: @Simon can you host tonight?", 1000L)
        val item = MentionDetector.detect(n, me)!!
        eq("Sam", item.from); eq("Gaming Club #general", item.where); eq(RequestKind.REQUEST, item.kind)
        eq("@Simon can you host tonight?", item.message)
        eq(null, MentionDetector.detect(DiscordNotification("Gaming Club #general", "Sam: anyone up for raids?", 1L), me))
        eq(null, MentionDetector.detect(DiscordNotification("Gaming Club #general", "Sam: email simon@example.com", 1L), me), "email is not a mention")
        eq(null, MentionDetector.detect(DiscordNotification("#general", "Ann: @everyone meeting at 8", 1L), me))
        check(MentionDetector.detect(DiscordNotification("#general", "Ann: @everyone meeting at 8", 1L), me.copy(includeEveryone = true)) != null)
        val dm = MentionDetector.detect(DiscordNotification("Jordan", "did you finish the map?", 5L, isGroup = false), me)!!
        eq("Jordan", dm.from); eq("Direct message", dm.where); eq(RequestKind.QUESTION, dm.kind)
        eq(null, MentionDetector.detect(DiscordNotification("Jordan", "hi", 5L, isGroup = false), me.copy(includeDirectMessages = false)))
        val styled = MentionDetector.detect(DiscordNotification("Server #art", "@thysbango nice work", 9L, sender = "Kai"), me)!!
        eq("Kai", styled.from); eq(RequestKind.MENTION, styled.kind)
    }

    T.test("discord board: de-duplicates re-posted notifications, statuses persist, reply needs approval") {
        val store = InMemoryBoardStore()
        val board = RequestBoard(store)
        val item = BoardItem("abc123", "Sam", "Club #general", "@Simon can you host?", RequestKind.REQUEST, 1_000_000L, conversationKey = "k1")
        check(board.add(item)); check(!board.add(item.copy(id = "other", receivedAt = 1_060_000L)))
        eq(1, RequestBoard(store).items.value.size, "reloaded")
        eq(RequestStatus.DONE, board.setStatus("abc", RequestStatus.DONE)?.status, "prefix id")
        eq(item.copy(status = RequestStatus.DONE), RequestBoard.decode(RequestBoard.encode(board.items.value)).single())
        board.setStatus("abc123", RequestStatus.OPEN)
        var sent: String? = null
        val skill = DiscordBoardSkill(board, { _, t -> sent = t; true })
        val list = skill.invoke("discord_requests", json { }, mctx())
        check(list.untrusted && "[abc123] Request from Sam" in list.content) { list.content }
        check(!skill.invoke("reply_discord_request", json { "id" to "abc123"; "text" to "Sure" }, mctx(ConfirmationGate { false })).success && sent == null)
        check(skill.invoke("reply_discord_request", json { "id" to "abc123"; "text" to "Sure, 8pm" }, mctx()).success)
        eq("Sure, 8pm", sent); eq(RequestStatus.DONE, board.find("abc123")?.status)
    }

    T.test("spotify: token then search; exact track opened in the app; no key falls back to Spotify search") {
        var tokenCalls = 0
        val http = FakeTransport { req ->
            when {
                req.url == "https://accounts.spotify.com/api/token" -> { tokenCalls++
                    check(req.headers["Authorization"] == "Basic " + java.util.Base64.getEncoder().encodeToString("id:secret".toByteArray()))
                    HttpResponse(200, "{\"access_token\":\"T\",\"expires_in\":3600}") }
                req.url.startsWith("https://api.spotify.com/v1/search?q=Daft+Punk") -> { check(req.headers["Authorization"] == "Bearer T")
                    HttpResponse(200, "{\"tracks\":{\"items\":[{\"name\":\"Digital Love\",\"uri\":\"spotify:track:2VEZx7NWsZ1D0eJ4uv5Fym\",\"artists\":[{\"name\":\"Daft Punk\"}],\"album\":{\"name\":\"Discovery\"},\"external_urls\":{\"spotify\":\"https://open.spotify.com/track/2VEZx7NWsZ1D0eJ4uv5Fym\"}}]}}") }
                else -> HttpResponse(404, "")
            }
        }
        val launcher = FakeLauncher()
        val skill = MusicSkill(SpotifyClient(http, { "id" to "secret" }), launcher)
        val r = skill.invoke("play_song", json { "query" to "Daft Punk - Digital Love" }, mctx())
        check(r.success && "Digital Love" in r.content) { r.content }
        eq("spotify:track:2VEZx7NWsZ1D0eJ4uv5Fym", launcher.opened.single().first)
        val found = skill.invoke("find_songs", json { "query" to "Daft Punk" }, mctx())
        check("Daft Punk — Digital Love (Discovery)" in found.content) { found.content }
        eq(1, tokenCalls, "token cached")
        val noKey = MusicSkill(SpotifyClient(http, { null }), launcher)
        check(noKey.invoke("play_song", json { "query" to "lofi beats" }, mctx()).success)
        eq("spotify:search:lofi%20beats", launcher.opened.last().first)
        check(skill.invoke("media_control", json { "action" to "next" }, mctx()).success); eq(MediaAction.NEXT, launcher.controls.single())
    }

    T.test("youtube: search by genre with the key, play by id or link, fall back to YouTube search") {
        val http = FakeTransport { req ->
            check(req.url.contains("key=YT") && req.url.contains("q=synthwave+mix")) { req.url }
            HttpResponse(200, "{\"items\":[{\"id\":{\"videoId\":\"abcdefghijk\"},\"snippet\":{\"title\":\"Synthwave &amp; Chill\",\"channelTitle\":\"Neon\"}}]}")
        }
        val launcher = FakeLauncher()
        val skill = VideoSkill(YouTubeClient(http) { "YT" }, launcher)
        val found = skill.invoke("find_videos", json { "query" to "synthwave mix" }, mctx())
        check("[abcdefghijk] Synthwave & Chill — Neon" in found.content) { found.content }
        check(skill.invoke("play_video", json { "video" to "https://youtu.be/abcdefghijk" }, mctx()).success)
        eq("vnd.youtube:abcdefghijk" to "https://www.youtube.com/watch?v=abcdefghijk", launcher.opened.last())
        eq("abcdefghijk", YouTubeClient.idFrom("https://www.youtube.com/watch?v=abcdefghijk&t=10"))
        val noKey = VideoSkill(YouTubeClient(http) { null }, launcher)
        check(noKey.invoke("find_videos", json { "query" to "lofi" }, mctx()).success)
        eq("https://www.youtube.com/results?search_query=lofi", launcher.opened.last().second)
    }
}
