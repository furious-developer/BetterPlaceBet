package com.betterplacebet.data.remote

import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.LiveStatItem
import com.betterplacebet.domain.model.LiveTimelineEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant

/**
 * Free, zero-auth ESPN Public Scoreboard & Summary API integration.
 * Provides real-time scores, match clocks, possession, shots on target, corners, cards,
 * scorers, and timeline events across Football (EPL, UCL, La Liga, Serie A, Bundesliga, HNL),
 * NBA, EuroLeague, NHL, NFL, and Tennis — consuming 0 Odds API requests!
 */
class EspnLiveService(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    suspend fun fetchScoreboard(espnPath: String, leagueLabel: String): Result<List<LiveMatchInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (espnPath.isBlank()) return@runCatching emptyList()
                val url = "https://site.api.espn.com/apis/site/v2/sports/$espnPath/scoreboard"
                val raw = getJsonString(url)
                val root = json.parseToJsonElement(raw).jsonObject
                val events = root["events"]?.jsonArray ?: return@runCatching emptyList()

                events.mapNotNull { evEl ->
                    val ev = evEl.jsonObject
                    val eventId = ev["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val dateStr = ev["date"]?.jsonPrimitive?.contentOrNull
                    val startMs = dateStr?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

                    val comp = ev["competitions"]?.jsonArray?.firstOrNull()?.jsonObject ?: return@mapNotNull null
                    val competitors = comp["competitors"]?.jsonArray ?: return@mapNotNull null
                    if (competitors.size < 2) return@mapNotNull null

                    val homeComp = competitors.firstOrNull {
                        it.jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "home"
                    }?.jsonObject ?: competitors[0].jsonObject
                    val awayComp = competitors.firstOrNull {
                        it.jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "away"
                    }?.jsonObject ?: competitors[1].jsonObject

                    val homeName = homeComp["team"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                        ?: homeComp["athlete"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                        ?: "Home"
                    val awayName = awayComp["team"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                        ?: awayComp["athlete"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull
                        ?: "Away"

                    val homeScore = homeComp["score"]?.jsonPrimitive?.contentOrNull ?: "0"
                    val awayScore = awayComp["score"]?.jsonPrimitive?.contentOrNull ?: "0"

                    val statusObj = comp["status"]?.jsonObject ?: ev["status"]?.jsonObject
                    val statusType = statusObj?.get("type")?.jsonObject
                    val state = statusType?.get("state")?.jsonPrimitive?.contentOrNull ?: "pre"
                    val shortDetail = statusType?.get("shortDetail")?.jsonPrimitive?.contentOrNull
                        ?: statusObj?.get("displayClock")?.jsonPrimitive?.contentOrNull
                        ?: "PRE"

                    // Quick inline details (goals/cards) if available on scoreboard
                    val details = comp["details"]?.jsonArray?.mapNotNull { detEl ->
                        val det = detEl.jsonObject
                        val clock = det["clock"]?.jsonObject?.get("displayValue")?.jsonPrimitive?.contentOrNull ?: ""
                        val typeText = det["type"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull ?: "Event"
                        val athlete = det["athletesInvolved"]?.jsonArray?.firstOrNull()?.jsonObject
                            ?.get("displayName")?.jsonPrimitive?.contentOrNull.orEmpty()
                        val isGoal = det["scoringPlay"]?.jsonPrimitive?.contentOrNull == "true"
                        val isRed = det["redCard"]?.jsonPrimitive?.contentOrNull == "true"
                        val isYellow = det["yellowCard"]?.jsonPrimitive?.contentOrNull == "true"
                        val evType = when {
                            isGoal -> "GOAL"
                            isRed -> "RED"
                            isYellow -> "YELLOW"
                            else -> "INFO"
                        }
                        if (clock.isBlank() && athlete.isBlank()) null
                        else LiveTimelineEvent(clock = clock, type = evType, team = "", detail = "$typeText ${if (athlete.isNotBlank()) "· $athlete" else ""}".trim())
                    }.orEmpty()

                    LiveMatchInfo(
                        espnEventId = eventId,
                        espnPath = espnPath,
                        leagueLabel = leagueLabel,
                        homeTeam = homeName,
                        awayTeam = awayName,
                        homeScore = homeScore,
                        awayScore = awayScore,
                        statusClock = shortDetail,
                        isLive = state == "in",
                        isFinished = state == "post",
                        startTimeEpochMs = startMs,
                        timeline = details,
                        lastUpdatedMs = System.currentTimeMillis()
                    )
                }
            }
        }

    /**
     * Fetches full live match statistics (possession, shots on target, corners, cards, scoring plays)
     * for the Live Match Center screen (free, 0 API quota).
     */
    suspend fun fetchMatchSummary(baseInfo: LiveMatchInfo): Result<LiveMatchInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "https://site.api.espn.com/apis/site/v2/sports/${baseInfo.espnPath}/summary?event=${baseInfo.espnEventId}"
                val raw = getJsonString(url)
                val root = json.parseToJsonElement(raw).jsonObject

                // Parse Boxscore Team Stats
                val statList = mutableListOf<LiveStatItem>()
                val boxTeams = root["boxscore"]?.jsonObject?.get("teams")?.jsonArray
                if (boxTeams != null && boxTeams.size >= 2) {
                    val t0Stats = boxTeams[0].jsonObject["statistics"]?.jsonArray.orEmpty()
                    val t1Stats = boxTeams[1].jsonObject["statistics"]?.jsonArray.orEmpty()
                    val t0Home = boxTeams[0].jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "home"
                    val homeStats = if (t0Home) t0Stats else t1Stats
                    val awayStats = if (t0Home) t1Stats else t0Stats

                    val awayMap = awayStats.associate { el ->
                        val o = el.jsonObject
                        val key = o["name"]?.jsonPrimitive?.contentOrNull ?: o["label"]?.jsonPrimitive?.contentOrNull ?: ""
                        key to (o["displayValue"]?.jsonPrimitive?.contentOrNull ?: "-")
                    }

                    val priorityNames = setOf(
                        "possessionPct", "totalShots", "shotsOnTarget", "wonCorners",
                        "yellowCards", "redCards", "foulsCommitted", "saves",
                        "fieldGoalPct", "threePointFieldGoalPct", "totalRebounds", "assists", "turnovers"
                    )

                    homeStats.forEach { el ->
                        val o = el.jsonObject
                        val name = o["name"]?.jsonPrimitive?.contentOrNull ?: ""
                        val label = o["label"]?.jsonPrimitive?.contentOrNull ?: name
                        val hVal = o["displayValue"]?.jsonPrimitive?.contentOrNull ?: "-"
                        val aVal = awayMap[name] ?: awayMap[label] ?: "-"
                        if (priorityNames.contains(name) || statList.size < 8) {
                            statList.add(LiveStatItem(label = label, homeValue = hVal, awayValue = aVal))
                        }
                    }
                }

                // Parse Key Events Timeline (Soccer keyEvents or NBA/NFL/NHL scoringPlays)
                val timeline = mutableListOf<LiveTimelineEvent>()
                val keyEvents = root["keyEvents"]?.jsonArray
                keyEvents?.forEach { evEl ->
                    val o = evEl.jsonObject
                    val clock = o["clock"]?.jsonObject?.get("displayValue")?.jsonPrimitive?.contentOrNull ?: ""
                    val typeTxt = o["type"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull ?: "Event"
                    val shortText = o["shortText"]?.jsonPrimitive?.contentOrNull
                        ?: o["text"]?.jsonPrimitive?.contentOrNull
                        ?: typeTxt
                    val teamName = o["team"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull ?: ""
                    val kind = when {
                        typeTxt.contains("Goal", true) -> "GOAL"
                        typeTxt.contains("Red", true) -> "RED"
                        typeTxt.contains("Yellow", true) -> "YELLOW"
                        else -> "INFO"
                    }
                    timeline.add(LiveTimelineEvent(clock = clock, type = kind, team = teamName, detail = shortText))
                }

                if (timeline.isEmpty()) {
                    val scoringPlays = root["scoringPlays"]?.jsonArray
                    scoringPlays?.takeLast(15)?.forEach { spEl ->
                        val o = spEl.jsonObject
                        val clock = o["clock"]?.jsonObject?.get("displayValue")?.jsonPrimitive?.contentOrNull ?: ""
                        val text = o["text"]?.jsonPrimitive?.contentOrNull ?: "Scoring play"
                        val teamName = o["team"]?.jsonObject?.get("displayName")?.jsonPrimitive?.contentOrNull ?: ""
                        timeline.add(LiveTimelineEvent(clock = clock, type = "SCORE", team = teamName, detail = text))
                    }
                }

                // Refresh score/clock from summary header if present
                val headerComp = root["header"]?.jsonObject?.get("competitions")?.jsonArray?.firstOrNull()?.jsonObject
                val headerStatus = headerComp?.get("status")?.jsonObject?.get("type")?.jsonObject
                val freshClock = headerStatus?.get("shortDetail")?.jsonPrimitive?.contentOrNull ?: baseInfo.statusClock
                val freshState = headerStatus?.get("state")?.jsonPrimitive?.contentOrNull
                val headerComps = headerComp?.get("competitors")?.jsonArray
                val freshHomeScore = headerComps?.firstOrNull { it.jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "home" }
                    ?.jsonObject?.get("score")?.jsonPrimitive?.contentOrNull ?: baseInfo.homeScore
                val freshAwayScore = headerComps?.firstOrNull { it.jsonObject["homeAway"]?.jsonPrimitive?.contentOrNull == "away" }
                    ?.jsonObject?.get("score")?.jsonPrimitive?.contentOrNull ?: baseInfo.awayScore

                baseInfo.copy(
                    homeScore = freshHomeScore,
                    awayScore = freshAwayScore,
                    statusClock = freshClock,
                    isLive = freshState?.let { it == "in" } ?: baseInfo.isLive,
                    isFinished = freshState?.let { it == "post" } ?: baseInfo.isFinished,
                    stats = statList.distinctBy { it.label }.take(10),
                    timeline = if (timeline.isNotEmpty()) timeline.reversed() else baseInfo.timeline,
                    lastUpdatedMs = System.currentTimeMillis()
                )
            }
        }

    private fun getJsonString(url: String): String {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", "BetterPlaceBet/2.1 Android")
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("ESPN HTTP ${resp.code}")
            return raw
        }
    }
}
