package ir.mariaplayer.util

import android.content.Context
import android.media.AudioDeviceInfo
import android.os.SystemClock
import ir.mariaplayer.autoplay.AlarmScheduler
import ir.mariaplayer.autoplay.AudioDeviceHelper
import ir.mariaplayer.autoplay.AutoPlayJson
import ir.mariaplayer.autoplay.AutoPlayStore
import ir.mariaplayer.autoplay.ConnectAction
import ir.mariaplayer.autoplay.DeviceKind
import ir.mariaplayer.autoplay.DeviceRule
import ir.mariaplayer.autoplay.ScheduledAlarm
import ir.mariaplayer.autoplay.classifyDeviceKind
import ir.mariaplayer.autoplay.computeNextAlarmMillis
import ir.mariaplayer.autoplay.isWithinQuietHours
import ir.mariaplayer.autoplay.matchDeviceRule
import ir.mariaplayer.comparatorFor
import ir.mariaplayer.data.Collection
import ir.mariaplayer.data.CollectionRepository
import ir.mariaplayer.data.CollectionRule
import ir.mariaplayer.data.CollectionRule.Format.AudioFormat
import ir.mariaplayer.data.CollectionRule.Pattern.Field
import ir.mariaplayer.data.CollectionRule.Script.TextScript
import ir.mariaplayer.data.CollectionRule.TrackState.StateKind
import ir.mariaplayer.data.QueryNormalizer
import ir.mariaplayer.data.RuleEvalContext
import ir.mariaplayer.data.SortMode
import ir.mariaplayer.data.Track
import ir.mariaplayer.feeds.FeedJson
import ir.mariaplayer.feeds.FeedParsersAndFetcher
import ir.mariaplayer.feeds.FeedRepository
import ir.mariaplayer.feeds.FeedSourceType
import ir.mariaplayer.feeds.FeedSubscription
import ir.mariaplayer.feeds.FeedSyncPolicy
import ir.mariaplayer.feeds.PodcastDirectory
import ir.mariaplayer.playback.PlaybackService
import java.util.Calendar
import kotlin.random.Random

/**
 * Lightweight, purely in-memory 2,500-track / 45-folder / nested-playlist
 * & Auto-Play offline test suite. Zero disk MP3s or persistent DataStore leaks.
 */
object VirtualStressTester {

    private data class VirtualFixture(
        val tracks: List<Track>,
        val evalCtx: RuleEvalContext,
        val folders: List<String>,
        val trashedIds: Set<Long>,
        val blacklistedIds: Set<Long>,
    )

    suspend fun runAll(
        context: Context,
        test: suspend (String, suspend () -> String) -> Unit,
    ) {
        var fixture: VirtualFixture? = null

        test("Virtual 2.5K: build 2500 tracks & 45 folders") {
            val t0 = SystemClock.elapsedRealtime()
            val fx = buildVirtualLibrary()
            fixture = fx
            val byFolder = fx.tracks.groupBy { it.folder }
            check(fx.tracks.size == 2500) { "size=${fx.tracks.size}" }
            check(byFolder.size == 45) { "folders=${byFolder.size}" }
            val ms = SystemClock.elapsedRealtime() - t0
            "2500 tracks · ${byFolder.size} folders (${ms}ms)"
        }

        test("Virtual 2.5K: weird & nested smart playlists") {
            val fx = fixture ?: buildVirtualLibrary().also { fixture = it }
            val t0 = SystemClock.elapsedRealtime()

            val carSmart = Collection(
                id = "sim_car",
                label = "🚗 جاده & FLAC",
                rule = CollectionRule.And(
                    listOf(
                        CollectionRule.Or(
                            listOf(
                                CollectionRule.Bitrate(minKbps = 320),
                                CollectionRule.And(
                                    listOf(
                                        CollectionRule.Format(setOf(AudioFormat.FLAC_LOSSLESS, AudioFormat.AAC_M4A)),
                                        CollectionRule.Script(setOf(TextScript.PERSIAN_ARABIC)),
                                    )
                                ),
                            )
                        ),
                        CollectionRule.Not(CollectionRule.TrackState(StateKind.HIGH_SKIP)),
                    )
                ),
                excludeFromOthers = true,
                pinnedTrackIds = setOf(fx.tracks[5].id, fx.tracks.first { it.id in fx.trashedIds }.id),
                excludedTrackIds = setOf(fx.tracks[10].id),
            )

            val malformedRegex = Collection(
                id = "sim_bad_rx",
                label = "BrokenRegex",
                rule = CollectionRule.Pattern("[unclosed(", setOf(Field.Title, Field.Folder)),
            )
            val weirdFoldersExcl = Collection(
                id = "sim_excl_folder",
                label = "NoPodcast",
                rule = CollectionRule.And(
                    listOf(
                        CollectionRule.Folder(setOf(fx.folders[1], fx.folders[2]), exclude = true),
                        CollectionRule.TrackState(StateKind.UNPLAYED),
                        CollectionRule.Year(minYear = 2015, maxYear = 2026),
                    )
                ),
            )
            val missingAndLyrics = Collection(
                id = "sim_tags_lrc",
                label = "Missing+Synced",
                rule = CollectionRule.Or(
                    listOf(
                        CollectionRule.TrackState(StateKind.MISSING_TAGS),
                        CollectionRule.TrackState(StateKind.HAS_LYRICS_SYNCED),
                        CollectionRule.Genre("Lo-Fi|Rock"),
                    )
                ),
            )
            val allCollections = listOf(carSmart, malformedRegex, weirdFoldersExcl, missingAndLyrics)
            val exclIds = CollectionRepository.computeExcludedIds(
                allTracks = fx.tracks,
                collections = allCollections,
                trashedIds = fx.trashedIds,
                blacklistedIds = fx.blacklistedIds,
                evalContext = fx.evalCtx,
            )

            val carResolved = CollectionRepository.resolveTracks(
                allTracks = fx.tracks,
                collection = carSmart,
                trashedIds = fx.trashedIds,
                blacklistedIds = fx.blacklistedIds,
                excludeIds = exclIds,
                evalContext = fx.evalCtx,
            )
            val badRxResolved = CollectionRepository.resolveTracks(fx.tracks, malformedRegex, fx.trashedIds, fx.blacklistedIds, exclIds, fx.evalCtx)
            val folderExclResolved = CollectionRepository.resolveTracks(fx.tracks, weirdFoldersExcl, fx.trashedIds, fx.blacklistedIds, exclIds, fx.evalCtx)
            val miscResolved = CollectionRepository.resolveTracks(fx.tracks, missingAndLyrics, fx.trashedIds, fx.blacklistedIds, exclIds, fx.evalCtx)

            check(carResolved.isNotEmpty()) { "carResolved empty" }
            check(carResolved.any { it.id == fx.tracks[5].id }) { "pin missing" }
            check(carResolved.none { it.id == fx.tracks[10].id }) { "local exclude leaked" }
            check(carResolved.none { it.id in fx.trashedIds || it.id in fx.blacklistedIds }) { "trash/blacklist leaked" }
            check(badRxResolved.isEmpty()) { "malformed regex should match 0" }
            check(folderExclResolved.none { it.folder == fx.folders[1] || it.folder == fx.folders[2] }) { "folder exclude leaked" }
            check(miscResolved.isNotEmpty()) { "miscResolved empty" }

            val ms = SystemClock.elapsedRealtime() - t0
            "car=${carResolved.size}, unplayed=${folderExclResolved.size}, misc=${miscResolved.size} (${ms}ms)"
        }

        test("Virtual 2.5K: 16 sorts × Persian/emoji search") {
            val fx = fixture ?: buildVirtualLibrary().also { fixture = it }
            val t0 = SystemClock.elapsedRealtime()
            var totalSorted = 0
            for (mode in SortMode.entries) {
                for (asc in listOf(true, false)) {
                    val sorted = fx.tracks.sortedWith(comparatorFor(mode, asc))
                    check(sorted.size == 2500) { "$mode size=${sorted.size}" }
                    if (mode == SortMode.DURATION && asc) {
                        check(sorted.first().durationMs <= sorted.last().durationMs) { "duration sort broken" }
                    }
                    totalSorted++
                }
            }
            val persianHits = fx.tracks.count {
                it.title.contains("جاده") || it.folder.contains("ماشین")
            }
            val emojiHits = fx.tracks.count { it.folder.contains("🚗") || it.title.contains("🔥") }
            val normSample = QueryNormalizer.normalize(
                rawTitle = "04 - [2025] Baroon_Mix @UpMusic 320kbps 🔥.mp3",
                rawArtist = "Chavoshi (Original)",
                filename = "04_Baroon_Mix.mp3",
            )
            check(persianHits > 0 && emojiHits > 0) { "hits=$persianHits/$emojiHits" }
            check(normSample.title.isNotBlank()) { "normalizer blank" }
            val ms = SystemClock.elapsedRealtime() - t0
            "$totalSorted full sorts · persian=$persianHits emoji=$emojiHits (${ms}ms)"
        }

        test("AutoPlay SSOT: Store + JSON round-trip") {
            val tmpRuleId = "__selftest_rule__"
            val tmpAlarmId = "__selftest_alarm__"
            try {
                val rule = DeviceRule(
                    id = tmpRuleId,
                    name = "Peugeot 207 BT",
                    address = "AA:BB:CC:DD:EE:FF",
                    kind = DeviceKind.CAR,
                    enabled = true,
                    connectAction = ConnectAction.PLAY_COLLECTION,
                    targetCollectionId = CollectionRepository.MUSIC_ID,
                    delaySeconds = 3,
                    autoVolumePercent = 80,
                    autoLaunchCarMode = true,
                )
                val alarm = ScheduledAlarm(
                    id = tmpAlarmId,
                    label = "SelfTest Wake",
                    enabled = false,
                    hour = 6,
                    minute = 45,
                    repeatDays = setOf(Calendar.MONDAY, Calendar.WEDNESDAY),
                    isWakeAlarm = true,
                    collectionId = CollectionRepository.ALL_ID,
                    specificTrackId = 42L,
                    resumeLastPlayback = true,
                    shuffle = true,
                    fadeInSeconds = 25,
                )
                AutoPlayStore.saveDeviceRule(context, rule)
                AutoPlayStore.saveAlarm(context, alarm)
                val snap = AutoPlayStore.snapshot(context)
                val roundTrip = AutoPlayJson.decodeConfig(AutoPlayJson.encodeConfig(snap))
                check(snap.deviceRules.any { it.id == tmpRuleId }) { "rule not in SSOT" }
                check(snap.alarms.any { it.id == tmpAlarmId }) { "alarm not in SSOT" }
                check(roundTrip.deviceRules.any { it.autoLaunchCarMode && it.id == tmpRuleId }) { "JSON device mismatch" }
                val decodedAlarm = roundTrip.alarms.firstOrNull { it.id == tmpAlarmId }
                check(decodedAlarm?.specificTrackId == 42L && decodedAlarm.resumeLastPlayback) { "JSON alarm mismatch" }
                "store + json verified"
            } finally {
                AlarmScheduler.cancelAlarm(context, tmpAlarmId)
                AutoPlayStore.deleteAlarm(context, tmpAlarmId)
                AutoPlayStore.deleteDeviceRule(context, tmpRuleId)
            }
        }

        test("AutoPlay: device classify & match priority") {
            check(classifyDeviceKind("Peugeot 207 BT", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) == DeviceKind.CAR)
            check(classifyDeviceKind("ماشین من", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) == DeviceKind.CAR)
            check(classifyDeviceKind("JBL Charge 5", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) == DeviceKind.SPEAKER)
            check(classifyDeviceKind("Galaxy Buds2", AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) == DeviceKind.HEADPHONES)

            val byCategory = DeviceRule(id = "cat", name = "Any Car", kind = DeviceKind.CAR)
            val byName = DeviceRule(id = "name", name = "Peugeot 207 BT", kind = DeviceKind.CAR)
            val byMac = DeviceRule(id = "mac", name = "Old", address = "11:22:33:44:55:66", kind = DeviceKind.CAR)
            val disabled = DeviceRule(id = "off", name = "Peugeot 207 BT", address = "11:22:33:44:55:66", enabled = false)
            val rules = listOf(disabled, byCategory, byName, byMac)

            check(matchDeviceRule("Peugeot 207 BT", "11:22:33:44:55:66", DeviceKind.CAR, rules)?.id == "mac")
            check(matchDeviceRule("Peugeot 207 BT", "99:88:77:66:55:44", DeviceKind.CAR, rules)?.id == "name")
            check(matchDeviceRule("Samand Handsfree", null, DeviceKind.CAR, rules)?.id == "cat")
            "MAC > Name > Kind > disabled skipped"
        }

        test("AutoPlay: alarm rollover & quiet hours") {
            val base = Calendar.getInstance().apply {
                set(2026, Calendar.APRIL, 13, 10, 0, 0) // Monday 10:00
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val sameDay = ScheduledAlarm(hour = 14, minute = 30, repeatDays = emptySet())
            val nextDay = ScheduledAlarm(hour = 8, minute = 0, repeatDays = emptySet())
            check(computeNextAlarmMillis(sameDay, base) > base)
            check(computeNextAlarmMillis(nextDay, base) - base > 18 * 3_600_000L)

            val wedOnly = ScheduledAlarm(hour = 7, minute = 0, repeatDays = setOf(Calendar.WEDNESDAY))
            val wedCal = Calendar.getInstance().apply { timeInMillis = computeNextAlarmMillis(wedOnly, base) }
            check(wedCal.get(Calendar.DAY_OF_WEEK) == Calendar.WEDNESDAY)

            check(isWithinQuietHours(23 * 60 + 30, 23 * 60, 7 * 60))
            check(isWithinQuietHours(2 * 60, 23 * 60, 7 * 60))
            check(!isWithinQuietHours(12 * 60, 23 * 60, 7 * 60))
            "rollover + weekday + quiet-hours ok"
        }

        test("AutoPlay: live OS routes & exact-alarm SSOT") {
            val known = AudioDeviceHelper.getKnownAudioDevices(context)
            val serviceFlow = PlaybackService.connectedDevicesFlow.value
            val exactOk = AlarmScheduler.canScheduleExactAlarms(context)
            "known=${known.size}, serviceFlow=${serviceFlow?.size ?: "standby"}, exactAlarm=$exactOk"
        }

        test("Virtual 2.5K: AutoPlay & Car queue resolution") {
            val fx = fixture ?: buildVirtualLibrary().also { fixture = it }
            val playlist = Collection(
                id = "sim_alarm_q",
                label = "Morning Drive",
                rule = CollectionRule.And(
                    listOf(
                        CollectionRule.Duration(minMs = 120_000L, maxMs = 420_000L),
                        CollectionRule.Not(CollectionRule.TrackState(StateKind.HIGH_SKIP)),
                    )
                ),
            )
            val queue = CollectionRepository.resolveTracks(
                allTracks = fx.tracks,
                collection = playlist,
                trashedIds = fx.trashedIds,
                blacklistedIds = fx.blacklistedIds,
                evalContext = fx.evalCtx,
            )
            check(queue.isNotEmpty()) { "resolved queue empty" }
            val targetId = queue.last().id
            val alarm = ScheduledAlarm(
                label = "Drive",
                collectionId = playlist.id,
                specificTrackId = targetId,
                shuffle = false,
            )
            val startIdx = queue.indexOfFirst { it.id == alarm.specificTrackId }.coerceAtLeast(0)
            check(queue[startIdx].id == targetId) { "specificTrackId miss" }
            check(queue.none { it.id in fx.trashedIds }) { "trashed track in alarm queue" }
            "queue=${queue.size} tracks · targetIdx=$startIdx"
        }

        test("Feeds: RSS + Telegram + GitHub parsers (offline)") {
            val rssXml = """
                <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
                  <channel><title>رادیو جادی</title>
                    <item><title>قسمت اول</title><itunes:duration>10:30</itunes:duration>
                      <enclosure url="https://cdn.test/ep1.mp3" type="audio/mpeg"/>
                    </item>
                  </channel>
                </rss>
            """.trimIndent()
            val rssRes = FeedParsersAndFetcher.parseRssOrAtom("f_rss", rssXml)
            check(rssRes.episodes.size == 1 && rssRes.episodes[0].durationMs == 630_000L) { "rss fail" }

            val tgHtml = """<div class="tgme_widget_message_wrap"><div class="tgme_widget_message_audio_title">Post</div><audio src="https://cdn.t.me/a.ogg"></audio></div>"""
            val tgRes = FeedParsersAndFetcher.parseTelegramPublicHtml("f_tg", tgHtml, "https://t.me/s/masoudsoftpodcast")
            check(tgRes.episodes.size == 1 && FeedParsersAndFetcher.normalizeTelegramUrl("@masoudsoftpodcast") == "https://t.me/s/masoudsoftpodcast") { "tg fail" }

            val ghUrl = "https://github.com/mablue/mablue.github.io/tree/main/media/podcast"
            val ghLoc = FeedParsersAndFetcher.parseGitHubTreeUrl(ghUrl)!!
            val ghEps = FeedParsersAndFetcher.parseGitHubTreeHtml(
                "f_gh",
                """<a href="/mablue/mablue.github.io/blob/main/media/podcast/show.mp3">show</a>""",
                ghLoc,
                "Mablue",
            )
            check(ghEps.size == 1 && ghEps[0].audioUrl.contains("raw.githubusercontent.com")) { "github fail" }
            "RSS+TG+GH ok · catalog=${PodcastDirectory.curated.size}"
        }

        test("Feeds: 12h non-retry policy & CollectionRule.Feed") {
            val now = 1_700_000_000_000L
            val sub = FeedSubscription(
                id = FeedRepository.DEFAULT_RADIOGEEK_ID,
                label = "🐧 رادیو جادی",
                sourceType = FeedSourceType.PODCAST_RSS,
                urls = listOf("https://anchor.fm/s/6048890/podcast/rss"),
                lastAttemptMs = now,
                lastError = "Offline",
            )
            check(!FeedSyncPolicy.shouldAutoSync(sub, 12, now + 3_600_000L)) { "retried too soon" }
            check(FeedSyncPolicy.shouldAutoSync(sub, 12, now + 12 * 3_600_000L)) { "missed 12h due" }
            val rssTrack = FeedParsersAndFetcher.parseRssOrAtom(
                sub.id,
                """<rss><channel><item><title>Ep</title><enclosure url="https://x.com/a.mp3" type="audio/mpeg"/></item></channel></rss>""",
            ).episodes.first().toTrack(sub.label, sub.sourceType)
            val resolved = CollectionRepository.resolveTracks(
                allTracks = emptyList(),
                collection = Collection("fc", sub.label, CollectionRule.Feed(sub.id)),
                feedTracksByFeedId = mapOf(sub.id to listOf(rssTrack)),
            )
            check(resolved.size == 1 && resolved[0].id < 0L) { "feed resolve fail" }
            "12h policy + negative trackId ok"
        }

        fixture = null
    }

    private fun buildVirtualLibrary(): VirtualFixture {
        val rng = Random(20261215)
        val folders = List(45) { idx ->
            when (idx % 9) {
                0 -> "آهنگ‌های ماشین 🚗 #$idx"
                1 -> "Podcasts/Tech & AI Ep.$idx"
                2 -> "[2025] #Remix_Live (Official) — خیلی_طولانی_$idx"
                3 -> "FLAC_Archive/Studio_24bit_$idx"
                4 -> "Audiobooks/فصل_${idx + 1}"
                5 -> "Workout 🔥 BPM_${120 + idx}"
                6 -> "فول آلبوم/۱۳۹${idx % 10}/TrackSet_$idx"
                7 -> "Chill & Lo-Fi 🌙/Vol.$idx"
                else -> "Singles/Misc_$idx"
            }
        }
        val exts = arrayOf("mp3" to "audio/mpeg", "flac" to "audio/flac", "m4a" to "audio/mp4",
            "opus" to "audio/opus", "wav" to "audio/wav", "wma" to "audio/x-ms-wma")
        val genres = arrayOf("Persian Pop", "Rock", "Lo-Fi", "Podcast", "Audiobook", "Electronic", null)
        val persianTitles = arrayOf("جاده چالوس", "بارون پاییزی", "شب‌های تهران", "آرامش", "قصه عشق")
        val latinTitles = arrayOf("Midnight Drive", "Neon Highway", "Deep Focus", "Morning Coffee", "Echoes")

        val nowSec = System.currentTimeMillis() / 1000L
        val played = HashSet<Long>(900)
        val playCounts = HashMap<Long, Int>(900)
        val skipCounts = HashMap<Long, Int>(300)
        val savedPos = HashMap<Long, Long>(200)
        val favs = HashSet<Long>(250)
        val bookmarks = HashSet<Long>(100)
        val anyLrc = HashSet<Long>(600)
        val syncedLrc = HashSet<Long>(300)
        val manualIds = HashSet<Long>(400)
        val trashed = HashSet<Long>(50)
        val blacklisted = HashSet<Long>(20)

        val tracks = ArrayList<Track>(2500)
        for (i in 1..2500) {
            val id = 100_000L + i
            val folder = folders[i % folders.size]
            val (ext, mime) = exts[i % exts.size]
            val missingTag = i % 19 == 0
            val title = when {
                i % 3 == 0 -> "${persianTitles[i % persianTitles.size]} ${if (i % 6 == 0) "🔥" else ""} #$i"
                else -> "${latinTitles[i % latinTitles.size]} ($i)"
            }
            val artist = if (missingTag) null else if (i % 2 == 0) "خواننده ${(i % 30) + 1}" else "Artist ${(i % 40) + 1}"
            val album = if (missingTag || i % 11 == 0) null else "Album ${(i % 60) + 1}"
            val durMs = when {
                i % 25 == 0 -> (95 + rng.nextInt(50)) * 60_000L // audiobook
                i % 10 == 0 -> (12 + rng.nextInt(40)) * 60_000L // podcast
                else -> (65 + rng.nextInt(280)) * 1_000L
            }
            val bitrate = when (ext) {
                "flac", "wav" -> 960 + (i % 4) * 110
                "mp3" -> listOf(128, 192, 256, 320)[i % 4]
                else -> 160 + (i % 3) * 64
            }
            val recentOffset = if (i % 4 == 0) rng.nextLong(25L * 86_400L) else rng.nextLong(400L * 86_400L)
            tracks += Track(
                id = id,
                title = title,
                artist = artist,
                album = album,
                durationMs = durMs,
                contentUri = "content://media/external/audio/media/$id",
                folder = folder,
                filename = "track_${i}_$ext.$ext",
                sizeBytes = (durMs / 1000L) * (bitrate * 125L),
                dateAddedSec = nowSec - recentOffset,
                bitrateKbps = bitrate,
                mimeType = mime,
                year = if (missingTag) 0 else 1998 + (i % 29),
                trackNumber = if (missingTag) 0 else (i % 14) + 1,
                genre = genres[i % genres.size],
            )
            if (i % 3 != 0) {
                played += id
                playCounts[id] = 1 + (i % 6)
            }
            if (i % 9 == 0) skipCounts[id] = 4
            if (i % 14 == 0) savedPos[id] = 35_000L
            if (i % 10 == 0) favs += id
            if (i % 25 == 0) bookmarks += id
            if (i % 4 == 0) anyLrc += id
            if (i % 8 == 0) syncedLrc += id
            if (i % 6 == 0) manualIds += id
            if (i in 2401..2450) trashed += id
            if (i in 2481..2500) blacklisted += id
        }
        return VirtualFixture(
            tracks = tracks,
            evalCtx = RuleEvalContext(
                playedIds = played,
                playCounts = playCounts,
                skipCounts = skipCounts,
                savedPositions = savedPos,
                favoriteIds = favs,
                bookmarkedIds = bookmarks,
                anyLyricsIds = anyLrc,
                syncedLyricsIds = syncedLrc,
                manualPlaylistTrackIds = manualIds,
                nowEpochSec = nowSec,
            ),
            folders = folders,
            trashedIds = trashed,
            blacklistedIds = blacklisted,
        )
    }
}
