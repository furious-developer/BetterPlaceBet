package com.betterplacebet.data.repository

import com.betterplacebet.data.local.BetterPlaceBetDatabase
import com.betterplacebet.data.local.CachedEventEntity
import com.betterplacebet.data.local.CachedPolymarketEntity
import com.betterplacebet.data.local.LiveTapePointEntity
import com.betterplacebet.data.local.OddsSnapshotEntity
import com.betterplacebet.data.local.PinnedWatchlistEntity
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.AzuroService
import com.betterplacebet.data.remote.ClobOrderLevelDto
import com.betterplacebet.data.remote.EspnLiveService
import com.betterplacebet.data.remote.GammaEventDto
import com.betterplacebet.data.remote.OddsApiService
import com.betterplacebet.data.remote.OddsBookmakerDto
import com.betterplacebet.data.remote.PolymarketClobService
import com.betterplacebet.data.remote.PolymarketGammaService
import com.betterplacebet.domain.math.BookmakerMarketQuote
import com.betterplacebet.domain.math.PoissonDerivedOddsEngine
import com.betterplacebet.domain.math.SharpConsensusEngine
import com.betterplacebet.domain.model.AzuroMarketCard
import com.betterplacebet.domain.model.BetStatus
import com.betterplacebet.domain.model.BookmakerMatrixRow
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.LeagueOption
import com.betterplacebet.domain.model.LiveMatchInfo
import com.betterplacebet.domain.model.LiveTapePoint
import com.betterplacebet.domain.model.MarketFilter
import com.betterplacebet.domain.model.MarketLine
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.OutcomeOdds
import com.betterplacebet.domain.model.PolymarketEventCard
import com.betterplacebet.domain.model.PolymarketOutcome
import com.betterplacebet.domain.model.SlipOcrResult
import com.betterplacebet.domain.model.SportType
import com.betterplacebet.domain.model.TimeHorizonFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale

class ScannerRepository(
    private val database: BetterPlaceBetDatabase,
    private val oddsApiService: OddsApiService,
    private val polymarketGammaService: PolymarketGammaService,
    private val polymarketClobService: PolymarketClobService,
    private val espnLiveService: EspnLiveService,
    private val azuroService: AzuroService,
    private val prefs: SecurePreferencesManager,
    private val json: Json
) {
    private val _liveScores = MutableStateFlow<List<LiveMatchInfo>>(emptyList())
    val liveScores: StateFlow<List<LiveMatchInfo>> = _liveScores.asStateFlow()

    private val _azuroMarkets = MutableStateFlow<List<AzuroMarketCard>>(emptyList())
    val azuroMarkets: StateFlow<List<AzuroMarketCard>> = _azuroMarkets.asStateFlow()

    private val _azuroFeedNotice = MutableStateFlow<String?>(null)
    val azuroFeedNotice: StateFlow<String?> = _azuroFeedNotice.asStateFlow()

    private val _dynamicLeagues = MutableStateFlow<Map<SportType, List<LeagueOption>>>(emptyMap())
    val dynamicLeagues: StateFlow<Map<SportType, List<LeagueOption>>> = _dynamicLeagues.asStateFlow()

    /** US-only domestic soft bookmakers unusable from Croatia/EU */
    private val usOnlySoftBookKeys = setOf(
        "draftkings", "fanduel", "betmgm", "williamhill_us", "caesars", "betrivers",
        "espnbet", "fanatics", "bovada", "mybookieag", "hardrockbet", "fliff",
        "ballybet", "betparx", "betus", "wynnbet", "superbook", "twinspires",
        "unibet_us", "betfred", "pointsbetus", "foxbet", "barstool", "si_sportsbook"
    )

    /**
     * Free (0 Odds API quota!) dynamic discovery of currently active leagues & tournaments
     * (especially active ATP/WTA tennis tournaments so Tennis never hits 404 off-season).
     */
    suspend fun refreshActiveDynamicLeagues(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = prefs.settings.value.oddsApiKey.trim()
            if (apiKey.isBlank()) return@runCatching 0
            val resp = oddsApiService.getActiveSports(apiKey)
            if (!resp.isSuccessful) return@runCatching 0

            val activeSports = resp.body().orEmpty().filter { it.active && !it.hasOutrights }
            if (activeSports.isEmpty()) return@runCatching 0

            val grouped = mutableMapOf<SportType, MutableList<LeagueOption>>()
            SportType.entries.forEach { sp ->
                grouped[sp] = sp.leagues.toMutableList()
            }

            for (dto in activeSports) {
                val sportType = when {
                    dto.key.startsWith("tennis_") -> SportType.TENNIS
                    dto.key.startsWith("soccer_") -> SportType.FOOTBALL
                    dto.key.startsWith("basketball_") -> SportType.NBA
                    dto.key.startsWith("icehockey_") -> SportType.NHL
                    dto.key.startsWith("americanfootball_") -> SportType.NFL
                    else -> null
                } ?: continue

                val list = grouped.getOrPut(sportType) { mutableListOf() }
                if (list.none { it.apiKey == dto.key }) {
                    val espnGuess = when {
                        dto.key.startsWith("tennis_atp_") -> "tennis/atp"
                        dto.key.startsWith("tennis_wta_") -> "tennis/wta"
                        dto.key == "soccer_uefa_europa_league" -> "soccer/uefa.europa"
                        dto.key == "soccer_france_ligue_one" -> "soccer/fra.1"
                        dto.key == "soccer_netherlands_eredivisie" -> "soccer/ned.1"
                        dto.key == "soccer_portugal_primeira_liga" -> "soccer/por.1"
                        else -> ""
                    }
                    val shortLbl = dto.title.trim().take(12)
                    list.add(
                        LeagueOption(
                            apiKey = dto.key,
                            shortLabel = shortLbl,
                            displayName = dto.title.ifBlank { dto.key },
                            espnPath = espnGuess,
                            isNicheOrSecondary = true
                        )
                    )
                }
            }

            // For Tennis: keep only active tournaments at the top so off-season slams don't 404
            val activeTennisKeys = activeSports.filter { it.key.startsWith("tennis_") }.map { it.key }.toSet()
            if (activeTennisKeys.isNotEmpty()) {
                val activeTennisOptions = grouped[SportType.TENNIS].orEmpty().filter { it.apiKey in activeTennisKeys }
                if (activeTennisOptions.isNotEmpty()) {
                    grouped[SportType.TENNIS] = activeTennisOptions.toMutableList()
                    val currentTennisKey = prefs.settings.value.activeLeagueKeyFor(SportType.TENNIS)
                    if (currentTennisKey !in activeTennisKeys) {
                        val preferred = activeTennisOptions.firstOrNull { it.apiKey.startsWith("tennis_atp_") }
                            ?: activeTennisOptions.first()
                        prefs.updateSettings { s ->
                            val updated = s.selectedLeagueKeys.toMutableMap()
                            updated[SportType.TENNIS] = preferred.apiKey
                            s.copy(selectedLeagueKeys = updated)
                        }
                    }
                }
            }

            _dynamicLeagues.value = grouped.mapValues { (_, list) -> list.take(14) }
            activeSports.size
        }
    }

    suspend fun refreshAzuroMarkets(
        sport: SportType?,
        fallbackCachedMatches: List<MatchOddsCard> = emptyList()
    ): Result<Int> {
        val s = prefs.settings.value
        return azuroService.fetchActivePolygonGames(s.azuroApiBaseUrl, s.azuroFrontendUrl, sport)
            .map { resp ->
                _azuroFeedNotice.value = resp.infoMessage
                if (resp.games.isNotEmpty()) {
                    _azuroMarkets.value = if (sport == null) {
                        resp.games
                    } else {
                        (resp.games + _azuroMarkets.value).distinctBy { it.gameId }
                    }
                    resp.games.size
                } else if (fallbackCachedMatches.isNotEmpty()) {
                    val bridged = AzuroService.buildBridgeCardsFromCachedMatches(
                        cachedMatches = fallbackCachedMatches,
                        frontendBaseUrl = s.azuroFrontendUrl
                    )
                    _azuroMarkets.value = bridged
                    bridged.size
                } else {
                    0
                }
            }
    }

    suspend fun calculateAzuroSlipQuote(legs: List<com.betterplacebet.domain.model.AzuroSlipLeg>): com.betterplacebet.domain.model.AzuroSlipQuote {
        return azuroService.calculateBetSlip(prefs.settings.value.azuroApiBaseUrl, legs)
    }

    private val sharpPriority = listOf(
        "pinnacle",
        "betfair_ex_eu",
        "betfair_ex_uk",
        "matchbook",
        "cloudbet",
        "betcris",
        "lowvig",
        "bookmaker",
        "betonlineag",
        "marathonbet"
    )

    private val teamAliases: Map<String, List<String>> = mapOf(
        "manchester united" to listOf("man utd", "man united", "mufc"),
        "manchester city" to listOf("man city", "mcfc"),
        "real madrid" to listOf("real", "rmcf"),
        "fc barcelona" to listOf("barca", "barcelona"),
        "dinamo zagreb" to listOf("gnk dinamo", "dinamo"),
        "hajduk split" to listOf("hnk hajduk", "hajduk"),
        "inter milan" to listOf("internazionale", "inter"),
        "paris saint germain" to listOf("psg", "paris sg"),
        "bayern munich" to listOf("bayern", "fc bayern"),
        "borussia dortmund" to listOf("bvb", "dortmund"),
        "atletico madrid" to listOf("atletico", "atleti"),
        "tottenham hotspur" to listOf("spurs", "tottenham"),
        "los angeles lakers" to listOf("lakers", "lal"),
        "boston celtics" to listOf("celtics", "bos"),
        "golden state warriors" to listOf("warriors", "gsw")
    )

    fun observeCachedMatches(
        sport: SportType?,
        marketFilter: MarketFilter
    ): Flow<List<MatchOddsCard>> {
        val isProp = marketFilter == MarketFilter.PLAYER_PROPS_NICHE
        val eventsFlow = if (sport == null) {
            database.eventDao().observeAllEventsByProp(isProp)
        } else {
            database.eventDao().observeEvents(sport.name, isProp)
        }
        val liveAndAzuroFlow = combine(_liveScores, _azuroMarkets) { live, azuro -> live to azuro }
        return combine(
            eventsFlow,
            database.polymarketDao().observeAll(),
            database.watchlistDao().observeAll(),
            liveAndAzuroFlow,
            prefs.settings
        ) { events, polyEntities, pinnedList, (liveList, azuroList), settings ->
            withContext(Dispatchers.Default) {
                val polyCards = polyEntities.mapNotNull { mapPolymarketEntity(it) }
                val pinnedIds = pinnedList.map { it.eventId }.toSet()
                val snapshots = if (events.isNotEmpty()) {
                    database.oddsSnapshotDao().getSnapshotsForEvents(events.map { it.eventId })
                } else {
                    emptyList()
                }
                val snapshotsByKey = snapshots.groupBy { "${it.eventId}|${it.marketKey}|${it.outcomeKey}" }

                events.map { entity ->
                    val matchedLive = liveList.firstOrNull { lv ->
                        teamsMatchQuery(entity.homeTeam, entity.awayTeam, normalizeTeamString("${lv.homeTeam} ${lv.awayTeam}"))
                    }
                    buildMatchCard(
                        entity = entity,
                        devigMethod = settings.devigMethod,
                        snapshotsByKey = snapshotsByKey,
                        polyCards = polyCards,
                        azuroCards = azuroList,
                        liveInfo = matchedLive,
                        isPinned = entity.eventId in pinnedIds
                    )
                }
            }
        }
    }

    fun observeLiveTape(eventId: String): Flow<List<LiveTapePoint>> =
        database.liveTapeDao().observeForEvent(eventId).map { list -> list.map { it.toDomain() } }

    fun observeCachedPolymarket(): Flow<List<PolymarketEventCard>> {
        return database.polymarketDao().observeAll().combine(prefs.settings) { entities, _ ->
            entities.mapNotNull { mapPolymarketEntity(it) }
        }
    }

    suspend fun toggleWatchlistPin(card: MatchOddsCard): Boolean = withContext(Dispatchers.IO) {
        val existing = database.watchlistDao().getAllSync().any { it.eventId == card.eventId }
        if (existing) {
            database.watchlistDao().remove(card.eventId)
            false
        } else {
            val h2h = card.markets.firstOrNull { it.marketKey == "h2h" }
            val homeOdds = findHomeOutcome(h2h?.outcomes.orEmpty(), card.homeTeam)?.sharpRawOdds
            val scoreStr = card.liveInfo?.let { "${it.homeScore}-${it.awayScore}" } ?: ""
            database.watchlistDao().upsert(
                PinnedWatchlistEntity(
                    eventId = card.eventId,
                    sport = card.sport.name,
                    leagueKey = prefs.settings.value.activeLeagueKeyFor(card.sport),
                    matchTitle = card.matchTitle,
                    homeTeam = card.homeTeam,
                    awayTeam = card.awayTeam,
                    commenceTimeEpochMs = card.commenceTimeEpochMs,
                    pinnedAtMs = System.currentTimeMillis(),
                    lastKnownScore = scoreStr,
                    lastSharpOddsHome = homeOdds
                )
            )
            true
        }
    }

    /**
     * Free, zero-auth ESPN live scoreboard refresh (0 Odds API quota consumed!).
     * Supports `sport == null` ("Svi sportovi") to sync live scores across all 5 sports for free!
     */
    suspend fun refreshLiveScores(sport: SportType?, leagueApiKey: String? = null): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetLeagues = if (sport == null) {
                    SportType.entries.mapNotNull { sp ->
                        val activeKey = prefs.settings.value.activeLeagueKeyFor(sp)
                        sp.leagues.firstOrNull { it.apiKey == activeKey } ?: sp.leagues.firstOrNull()
                    }
                } else {
                    val activeKey = leagueApiKey ?: prefs.settings.value.activeLeagueKeyFor(sport)
                    if (sport == SportType.FOOTBALL) {
                        val primary = sport.leagues.firstOrNull { it.apiKey == activeKey }
                        val others = sport.leagues.filter { it.apiKey != activeKey }.take(2)
                        listOfNotNull(primary) + others
                    } else {
                        sport.leagues.filter { it.apiKey == activeKey }.ifEmpty { sport.leagues.take(1) }
                    }
                }

                val collected = mutableListOf<LiveMatchInfo>()
                for (lg in targetLeagues) {
                    if (lg.espnPath.isBlank()) continue
                    espnLiveService.fetchScoreboard(lg.espnPath, lg.shortLabel)
                        .onSuccess { collected.addAll(it) }
                }

                if (collected.isNotEmpty()) {
                    // Merge with existing live scores from other sports/leagues
                    val merged = (collected + _liveScores.value).distinctBy { it.espnEventId }
                    _liveScores.value = merged
                }
                collected.size
            }
        }

    /**
     * Loads full live match stats + event timeline from ESPN AND appends a point to the Room Live Odds Tape!
     */
    suspend fun fetchLiveMatchCenterDetails(card: MatchOddsCard): Result<LiveMatchInfo?> =
        withContext(Dispatchers.IO) {
            runCatching {
                var liveBase = card.liveInfo
                if (liveBase == null) {
                    val activeKey = prefs.settings.value.activeLeagueKeyFor(card.sport)
                    refreshLiveScores(card.sport, activeKey)
                    liveBase = _liveScores.value.firstOrNull { lv ->
                        teamsMatchQuery(card.homeTeam, card.awayTeam, normalizeTeamString("${lv.homeTeam} ${lv.awayTeam}"))
                    }
                }
                val enriched = if (liveBase != null) {
                    espnLiveService.fetchMatchSummary(liveBase).getOrDefault(liveBase)
                } else {
                    null
                }
                if (enriched != null) {
                    _liveScores.value = (listOf(enriched) + _liveScores.value).distinctBy { it.espnEventId }
                }
                recordLiveTapePoint(card, enriched)
                enriched
            }
        }

    private suspend fun recordLiveTapePoint(card: MatchOddsCard, liveInfo: LiveMatchInfo?) {
        val h2h = card.markets.firstOrNull { it.marketKey == "h2h" } ?: card.markets.firstOrNull()
        val outcomes = h2h?.outcomes.orEmpty()
        if (outcomes.size < 2) return

        val drawOut = outcomes.firstOrNull { it.name.contains("draw", true) || it.name.equals("x", true) }
        val homeOut = findHomeOutcome(outcomes, card.homeTeam) ?: outcomes.first()
        val awayOut = outcomes.firstOrNull {
            it !== homeOut && it !== drawOut && (it.name.contains(card.awayTeam, true) || card.awayTeam.contains(it.name, true))
        } ?: outcomes.lastOrNull { it !== homeOut && it !== drawOut } ?: outcomes.last()

        val homeOdds = homeOut.sharpRawOdds
        val awayOdds = awayOut.sharpRawOdds
        val drawOdds = drawOut?.sharpRawOdds
        val polyPrice = homeOut.polymarketPrice
        val latestEventNote = liveInfo?.timeline?.firstOrNull()?.let { "${it.clock} ${it.detail}" }.orEmpty()

        database.liveTapeDao().insert(
            LiveTapePointEntity(
                eventId = card.eventId,
                timestampMs = System.currentTimeMillis(),
                clockLabel = liveInfo?.statusClock ?: "PRE",
                homeScore = liveInfo?.homeScore ?: "0",
                awayScore = liveInfo?.awayScore ?: "0",
                sharpOddsHome = homeOdds,
                sharpOddsDraw = drawOdds,
                sharpOddsAway = awayOdds,
                polymarketHomePrice = polyPrice,
                eventNote = latestEventNote
            )
        )
        database.liveTapeDao().pruneOld(System.currentTimeMillis() - 7L * 24 * 3600 * 1000)
    }

    /**
     * Quota-guarded manual refresh respecting the selected TimeHorizonFilter (LIVE / 24h / 3d / 7d / All).
     * Also records live odds tape points and runs Auto-CLV harvesting on pending bets at zero extra API cost.
     */
    suspend fun refreshSportOdds(
        sport: SportType,
        marketFilter: MarketFilter,
        leagueKeyOverride: String? = null,
        timeHorizon: TimeHorizonFilter = TimeHorizonFilter.HOURS_24,
        preserveExistingCache: Boolean = false
    ): Result<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = prefs.settings.value.oddsApiKey.trim()
            require(apiKey.isNotBlank()) {
                "The Odds API key is not configured. Add your free-tier key in Wallet & Settings (or use free Live Scores & Polymarket with 0 API key)."
            }

            val isPropOrNiche = marketFilter == MarketFilter.PLAYER_PROPS_NICHE
            val sportKey = leagueKeyOverride?.takeIf { it.isNotBlank() }
                ?: if (isPropOrNiche) sport.nicheOddsApiKey else prefs.settings.value.activeLeagueKeyFor(sport)
            val marketsParam = if (isPropOrNiche) "h2h,totals" else "h2h,spreads,totals"

            val now = Instant.now()
            val commenceFrom: String? = when (timeHorizon) {
                TimeHorizonFilter.LIVE -> now.minus(4, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS).toString()
                else -> now.minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS).toString()
            }
            val commenceTo: String? = when (timeHorizon) {
                TimeHorizonFilter.LIVE -> now.plus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS).toString()
                TimeHorizonFilter.HOURS_24 -> now.plus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS).toString()
                TimeHorizonFilter.DAYS_3 -> now.plus(72, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS).toString()
                TimeHorizonFilter.DAYS_7 -> now.plus(168, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS).toString()
                TimeHorizonFilter.ALL -> null
            }

            val response = oddsApiService.getSportOdds(
                sportKey = sportKey,
                apiKey = apiKey,
                regions = "eu,uk,us",
                markets = marketsParam,
                commenceTimeFrom = commenceFrom,
                commenceTimeTo = commenceTo
            )

            val remaining = response.headers()["x-requests-remaining"]?.toIntOrNull()
            val used = response.headers()["x-requests-used"]?.toIntOrNull()
            if (remaining != null || used != null) {
                prefs.updateQuota(remaining, used)
            }

            if (!response.isSuccessful) {
                val errBody = response.errorBody()?.string().orEmpty().take(240)
                when (response.code()) {
                    401 -> error("Invalid Odds API key (HTTP 401). Check your key in Wallet & Settings.")
                    429 -> error("Odds API quota or rate limit reached (HTTP 429). Remaining: ${remaining ?: 0}.")
                    404 -> error("League '$sportKey' currently has no active odds feed on The Odds API.")
                    else -> error("Odds API HTTP ${response.code()}: $errBody")
                }
            }

            val dtos = response.body().orEmpty()
            val fetchedAt = System.currentTimeMillis()
            val entities = mutableListOf<CachedEventEntity>()
            val newSnapshots = mutableListOf<OddsSnapshotEntity>()

            for (dto in dtos) {
                val commenceMs = runCatching { Instant.parse(dto.commenceTime).toEpochMilli() }.getOrDefault(fetchedAt)
                val sharpBook = selectPrimarySharpBookmaker(dto.bookmakers)
                val sharpName = sharpBook?.title ?: dto.bookmakers.firstOrNull()?.title ?: "Consensus"

                entities.add(
                    CachedEventEntity(
                        eventId = dto.id,
                        sport = sport.name,
                        isPropOrNiche = isPropOrNiche,
                        leagueName = dto.sportTitle.ifBlank { sport.displayName },
                        homeTeam = dto.homeTeam,
                        awayTeam = dto.awayTeam,
                        commenceTimeEpochMs = commenceMs,
                        fetchedAtEpochMs = fetchedAt,
                        sharpSourceName = sharpName,
                        rawBookmakersJson = json.encodeToString(dto.bookmakers)
                    )
                )

                sharpBook?.markets?.forEach { market ->
                    market.outcomes.forEach { outcome ->
                        if (outcome.price > 1.0) {
                            val outcomeKey = formatOutcomeKey(outcome.name, outcome.point, outcome.description)
                            newSnapshots.add(
                                OddsSnapshotEntity(
                                    eventId = dto.id,
                                    marketKey = market.key,
                                    outcomeKey = outcomeKey,
                                    sharpBookmaker = sharpName,
                                    rawOdds = outcome.price,
                                    recordedAtEpochMs = fetchedAt
                                )
                            )
                        }
                    }
                }
            }

            if (!preserveExistingCache) {
                if (isPropOrNiche) {
                    database.eventDao().clearSportNicheExcludingProps(sport.name)
                } else {
                    database.eventDao().clearSportEvents(sport.name, false)
                }
            }
            if (entities.isNotEmpty()) {
                database.eventDao().upsertAll(entities)
            }
            database.eventDao().pruneExpired(fetchedAt - 12L * 3600 * 1000)
            if (newSnapshots.isNotEmpty()) {
                database.oddsSnapshotDao().insertAll(newSnapshots)
            }
            database.oddsSnapshotDao().pruneOldSnapshots(fetchedAt - 7L * 24 * 3600 * 1000)

            // Record live odds tape points for any events currently in-play or pinned
            val liveList = _liveScores.value
            val pinnedIds = database.watchlistDao().getAllSync().map { it.eventId }.toSet()
            val method = prefs.settings.value.devigMethod
            entities.forEach { entity ->
                val matchedLive = liveList.firstOrNull { lv ->
                    teamsMatchQuery(entity.homeTeam, entity.awayTeam, normalizeTeamString("${lv.homeTeam} ${lv.awayTeam}"))
                }
                if (entity.eventId in pinnedIds || matchedLive?.isLive == true) {
                    val card = buildMatchCard(entity, method, emptyMap(), emptyList(), matchedLive, entity.eventId in pinnedIds)
                    recordLiveTapePoint(card, matchedLive)
                }
            }

            val clvHarvestedCount = autoHarvestClosingOdds(entities, method)
            entities.size to clvHarvestedCount
        }
    }

    private suspend fun autoHarvestClosingOdds(
        freshEntities: List<CachedEventEntity>,
        devigMethod: DevigMethod
    ): Int {
        if (freshEntities.isEmpty()) return 0
        val pendingBets = database.betDao().getAllBetsSync()
            .filter { it.status == BetStatus.PENDING.name }
        if (pendingBets.isEmpty()) return 0

        val nowMs = System.currentTimeMillis()
        val threeHoursMs = 3L * 3600 * 1000
        var updatedCount = 0

        val freshCards = freshEntities
            .filter { it.commenceTimeEpochMs - nowMs <= threeHoursMs }
            .map { entity -> buildMatchCard(entity, devigMethod, emptyMap(), emptyList(), null, false) }

        for (bet in pendingBets) {
            val betMatchNorm = normalizeTeamString(bet.matchName)
            val betSelNorm = normalizeTeamString(bet.selection)
            val matchedCard = freshCards.firstOrNull { card ->
                teamsMatchQuery(card.homeTeam, card.awayTeam, betMatchNorm)
            } ?: continue

            val matchedOutcome = matchedCard.markets
                .flatMap { it.outcomes }
                .firstOrNull { out ->
                    val outNorm = normalizeTeamString(out.name)
                    outNorm.contains(betSelNorm) || betSelNorm.contains(outNorm) ||
                        tokensOverlap(outNorm, betSelNorm)
                } ?: continue

            if (matchedOutcome.fairDecimalOdds > 1.01) {
                database.betDao().updateClosingOdds(bet.id, matchedOutcome.fairDecimalOdds)
                updatedCount++
            }
        }
        return updatedCount
    }

    suspend fun enrichOcrWithCachedFairOdds(ocr: SlipOcrResult): SlipOcrResult = withContext(Dispatchers.Default) {
        val allCached = database.eventDao().getAllEventsSync()
        if (allCached.isEmpty()) return@withContext ocr

        val devigMethod = prefs.settings.value.devigMethod
        val allCards = allCached.map { buildMatchCard(it, devigMethod, emptyMap(), emptyList(), null, false) }

        // Enrich multi-leg batch parlay legs if present (direct Odds API first, then Dixon-Coles derived fallback!)
        val enrichedBatchLegs = if (ocr.batchLegs.isNotEmpty()) {
            ocr.batchLegs.map { leg ->
                val legNorm = normalizeTeamString(leg.label)
                val matchedCard = allCards.firstOrNull { c ->
                    teamsMatchQuery(c.homeTeam, c.awayTeam, legNorm)
                }
                val matchedOut = matchedCard?.markets?.flatMap { it.outcomes }?.firstOrNull { out ->
                    val outNorm = normalizeTeamString(out.name)
                    legNorm.contains(outNorm) || tokensOverlap(outNorm, legNorm)
                }
                val derivedFair = if (matchedOut == null && matchedCard != null) {
                    PoissonDerivedOddsEngine.deriveForCard(matchedCard)?.let { d ->
                        PoissonDerivedOddsEngine.matchDerivedFairOddsForText(d, leg.label, leg.label)
                    }
                } else null
                when {
                    matchedOut != null -> leg.copy(fairOdds = matchedOut.fairDecimalOdds)
                    derivedFair != null -> leg.copy(fairOdds = derivedFair)
                    else -> leg
                }
            }
        } else {
            emptyList()
        }

        val ocrMatchNorm = normalizeTeamString(ocr.matchName)
        val ocrSelNorm = normalizeTeamString(ocr.selection)
        val matchedCard = allCards.firstOrNull { card ->
            teamsMatchQuery(card.homeTeam, card.awayTeam, ocrMatchNorm)
        } ?: return@withContext ocr.copy(batchLegs = enrichedBatchLegs)

        val matchedOutcome = matchedCard.markets
            .flatMap { it.outcomes }
            .firstOrNull { out ->
                val outNorm = normalizeTeamString(out.name)
                outNorm.contains(ocrSelNorm) || ocrSelNorm.contains(outNorm) || tokensOverlap(outNorm, ocrSelNorm)
            }

        if (matchedOutcome != null) {
            ocr.copy(
                autoMatchedFairOdds = matchedOutcome.fairDecimalOdds,
                autoMatchedEventTitle = matchedCard.matchTitle,
                autoMatchedSharpSource = matchedCard.sharpSourceName,
                batchLegs = enrichedBatchLegs
            )
        } else {
            val derivedFair = PoissonDerivedOddsEngine.deriveForCard(matchedCard)?.let { d ->
                PoissonDerivedOddsEngine.matchDerivedFairOddsForText(d, ocr.market, ocr.selection)
            }
            if (derivedFair != null) {
                ocr.copy(
                    autoMatchedFairOdds = derivedFair,
                    autoMatchedEventTitle = matchedCard.matchTitle,
                    autoMatchedSharpSource = "${matchedCard.sharpSourceName} · Dixon-Coles",
                    batchLegs = enrichedBatchLegs
                )
            } else {
                ocr.copy(autoMatchedEventTitle = matchedCard.matchTitle, batchLegs = enrichedBatchLegs)
            }
        }
    }

    suspend fun fetchEventPlayerProps(event: MatchOddsCard): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val apiKey = prefs.settings.value.oddsApiKey.trim()
            require(apiKey.isNotBlank()) { "Add your Odds API key in Wallet & Settings first." }

            val sportKey = prefs.settings.value.activeLeagueKeyFor(event.sport)
            val response = oddsApiService.getEventOdds(
                sportKey = sportKey,
                eventId = event.eventId,
                apiKey = apiKey,
                regions = "eu,us",
                markets = event.sport.playerPropMarkets
            )
            val remaining = response.headers()["x-requests-remaining"]?.toIntOrNull()
            val used = response.headers()["x-requests-used"]?.toIntOrNull()
            if (remaining != null || used != null) {
                prefs.updateQuota(remaining, used)
            }
            if (!response.isSuccessful) {
                error("Player Props HTTP ${response.code()}: ${response.errorBody()?.string().orEmpty().take(180)}")
            }
            val dto = response.body() ?: error("Empty player props response.")
            val fetchedAt = System.currentTimeMillis()
            val sharpBook = selectPrimarySharpBookmaker(dto.bookmakers)
            val entity = CachedEventEntity(
                eventId = "${dto.id}_props",
                sport = event.sport.name,
                isPropOrNiche = true,
                leagueName = "${dto.sportTitle} · Player Props",
                homeTeam = dto.homeTeam,
                awayTeam = dto.awayTeam,
                commenceTimeEpochMs = event.commenceTimeEpochMs,
                fetchedAtEpochMs = fetchedAt,
                sharpSourceName = sharpBook?.title ?: dto.bookmakers.firstOrNull()?.title ?: "Market",
                rawBookmakersJson = json.encodeToString(dto.bookmakers)
            )
            database.eventDao().upsertAll(listOf(entity))
            dto.bookmakers.sumOf { it.markets.size }
        }
    }

    suspend fun refreshPolymarketMarkets(includeAllCategories: Boolean = false): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sportsEvents = polymarketGammaService.getActiveSportsEvents(limit = 50)
                val extraEvents = if (includeAllCategories) {
                    runCatching { polymarketGammaService.getAllActiveEvents(limit = 60) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                val combined = (sportsEvents + extraEvents).distinctBy { it.id.ifBlank { it.slug } }
                val cached = mapAndEnrichPolymarketEvents(combined)
                if (cached.isNotEmpty()) {
                    database.polymarketDao().clearAll()
                    database.polymarketDao().upsertAll(cached)
                }
                cached.size
            }
        }

    private suspend fun mapAndEnrichPolymarketEvents(events: List<GammaEventDto>): List<CachedPolymarketEntity> {
        val fetchedAt = System.currentTimeMillis()
        val cached = mutableListOf<CachedPolymarketEntity>()

        for ((index, event) in events.withIndex()) {
            val primaryMarket = event.markets.firstOrNull { !it.closed && it.active } ?: continue
            val labels = parseStringList(primaryMarket.outcomes)
            val prices = parseStringList(primaryMarket.outcomePrices).mapNotNull { it.toDoubleOrNull() }
            val tokenIds = parseStringList(primaryMarket.clobTokenIds)
            if (labels.size < 2 || prices.size < 2) continue

            val outcomes = labels.indices.mapNotNull { i ->
                val price = prices.getOrNull(i) ?: return@mapNotNull null
                if (price <= 0.005 || price >= 0.995) return@mapNotNull null
                val tokenId = tokenIds.getOrNull(i).orEmpty()

                var bestBid: Double? = null
                var bestAsk: Double? = null
                var vwap100: Double? = null
                var spreadPct: Double? = null
                var bookLiq = primaryMarket.liquidityNum ?: event.liquidity ?: 0.0

                if (index < 15 && tokenId.isNotBlank()) {
                    runCatching {
                        val book = polymarketClobService.getOrderBook(tokenId)
                        bestBid = book.bids.mapNotNull { it.price.toDoubleOrNull() }.maxOrNull()
                        bestAsk = book.asks.mapNotNull { it.price.toDoubleOrNull() }.minOrNull()
                        vwap100 = computeOrderbookVwapPrice(book.asks, targetUsdNotional = 100.0)
                        if (bestBid != null && bestAsk != null && bestAsk!! > 0.0) {
                            spreadPct = ((bestAsk!! - bestBid!!) / bestAsk!!) * 100.0
                        }
                        val bidDepth = book.bids.take(6).sumOf {
                            (it.price.toDoubleOrNull() ?: 0.0) * (it.size.toDoubleOrNull() ?: 0.0)
                        }
                        val askDepth = book.asks.take(6).sumOf {
                            (it.price.toDoubleOrNull() ?: 0.0) * (it.size.toDoubleOrNull() ?: 0.0)
                        }
                        if (bidDepth + askDepth > 0.0) bookLiq = bidDepth + askDepth
                    }
                }

                val effectivePrice = vwap100 ?: bestAsk?.takeIf { it in 0.01..0.99 } ?: price
                PolymarketOutcome(
                    label = labels[i],
                    tokenId = tokenId,
                    sharePrice = bestAsk?.takeIf { it in 0.01..0.99 } ?: price,
                    decimalOdds = 1.0 / effectivePrice,
                    bestBid = bestBid,
                    bestAsk = bestAsk,
                    vwapPriceFor100Usd = vwap100,
                    spreadPercent = spreadPct,
                    liquidityUsd = bookLiq
                )
            }

            if (outcomes.size < 2) continue
            val sportGuess = guessSportFromText("${event.title} ${primaryMarket.question}")
            val endMs = event.endDate?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

            cached.add(
                CachedPolymarketEntity(
                    id = event.id.ifBlank { primaryMarket.id },
                    slug = event.slug,
                    title = event.title.ifBlank { primaryMarket.question },
                    question = primaryMarket.question.ifBlank { event.title },
                    sportGuess = sportGuess?.name,
                    endDateEpochMs = endMs,
                    volumeUsd = event.volume ?: primaryMarket.volumeNum ?: 0.0,
                    liquidityUsd = event.liquidity ?: primaryMarket.liquidityNum ?: 0.0,
                    outcomesJson = json.encodeToString(outcomes),
                    fetchedAtEpochMs = fetchedAt
                )
            )
        }
        return cached
    }

    private fun computeOrderbookVwapPrice(asks: List<ClobOrderLevelDto>, targetUsdNotional: Double): Double? {
        val levels = asks.mapNotNull { lvl ->
            val p = lvl.price.toDoubleOrNull()?.takeIf { it in 0.005..0.995 } ?: return@mapNotNull null
            val s = lvl.size.toDoubleOrNull()?.takeIf { it > 0.0 } ?: return@mapNotNull null
            p to s
        }.sortedBy { it.first }

        if (levels.isEmpty()) return null
        var remainingUsd = targetUsdNotional
        var totalShares = 0.0
        var totalCostUsd = 0.0

        for ((price, sizeShares) in levels) {
            val levelUsd = price * sizeShares
            if (levelUsd >= remainingUsd) {
                totalShares += remainingUsd / price
                totalCostUsd += remainingUsd
                remainingUsd = 0.0
                break
            } else {
                totalShares += sizeShares
                totalCostUsd += levelUsd
                remainingUsd -= levelUsd
            }
        }
        return if (totalShares > 0.0) (totalCostUsd / totalShares).coerceIn(0.01, 0.99) else null
    }

    /**
     * WorkManager background alert scanner: checks pinned sport +EV/Arb AND Watchlist steam (>5%) / live goals!
     */
    suspend fun scanPinnedSportForAlerts(
        sport: SportType,
        minEvPercent: Double
    ): List<String> = withContext(Dispatchers.IO) {
        val alerts = mutableListOf<String>()
        refreshLiveScores(sport)
        val refreshRes = refreshSportOdds(sport, MarketFilter.MAIN_LINES)
        refreshPolymarketMarkets(includeAllCategories = false)

        // Check Watchlist matches for live goals or >5% sharp steam drops across all cached sports
        val pinned = database.watchlistDao().getAllSync()
        val liveList = _liveScores.value
        val allEntities = database.eventDao().getAllEventsSync()
        val entities = allEntities.filter { it.sport == sport.name && !it.isPropOrNiche }
        val settings = prefs.settings.value
        val method = settings.devigMethod

        for (pin in pinned) {
            val lv = liveList.firstOrNull {
                teamsMatchQuery(pin.homeTeam, pin.awayTeam, normalizeTeamString("${it.homeTeam} ${it.awayTeam}"))
            }
            val newScore = lv?.let { "${it.homeScore}-${it.awayScore}" }
            if (lv != null && lv.isLive && !newScore.isNullOrBlank() && pin.lastKnownScore.isNotBlank() && newScore != pin.lastKnownScore) {
                alerts.add("⚽ GOAL / SCORE: ${pin.matchTitle} now $newScore (${lv.statusClock})")
            }

            val cachedEv = allEntities.firstOrNull { it.eventId == pin.eventId }
            val newHomeOdds = cachedEv?.let {
                val card = buildMatchCard(it, method, emptyMap(), emptyList(), lv, true)
                val h2h = card.markets.firstOrNull { m -> m.marketKey == "h2h" }
                findHomeOutcome(h2h?.outcomes.orEmpty(), card.homeTeam)?.sharpRawOdds
            }
            if (newHomeOdds != null && pin.lastSharpOddsHome != null && pin.lastSharpOddsHome > 1.0) {
                val dropPct = ((pin.lastSharpOddsHome - newHomeOdds) / pin.lastSharpOddsHome) * 100.0
                if (dropPct >= 5.0) {
                    alerts.add(
                        "📉 STEAM -${String.format(Locale.US, "%.1f", dropPct)}%: ${pin.matchTitle} " +
                            "(${String.format(Locale.US, "%.2f", pin.lastSharpOddsHome)} → ${String.format(Locale.US, "%.2f", newHomeOdds)})"
                    )
                }
            }
            if (newScore != null || newHomeOdds != null) {
                database.watchlistDao().updateLiveSnapshot(pin.eventId, newScore ?: pin.lastKnownScore, newHomeOdds ?: pin.lastSharpOddsHome)
            }
        }

        if (refreshRes.isFailure) return@withContext alerts

        val polyCards = database.polymarketDao().getAllSync().mapNotNull { mapPolymarketEntity(it) }
        val snapshots = if (entities.isNotEmpty()) {
            database.oddsSnapshotDao().getSnapshotsForEvents(entities.map { it.eventId })
        } else {
            emptyList()
        }
        val snapshotsByKey = snapshots.groupBy { "${it.eventId}|${it.marketKey}|${it.outcomeKey}" }

        entities.forEach { entity ->
            val card = buildMatchCard(entity, method, snapshotsByKey, polyCards, null, false)
            if ((card.polymarketArbPercent ?: 0.0) >= 0.5 &&
                (BookmakerVenue.POLYMARKET in settings.enabledVenues || BookmakerVenue.AZURO in settings.enabledVenues)
            ) {
                alerts.add("ARB ${String.format(Locale.US, "%.2f", card.polymarketArbPercent)}%: ${card.matchTitle} (Crypto vs ${card.sharpSourceName})")
            }
            card.markets.forEach { market ->
                market.outcomes.forEach { out ->
                    val candidateOffers = mutableListOf<Pair<String, Double>>()
                    if (BookmakerVenue.AZURO in settings.enabledVenues && out.azuroDecimalOdds != null) {
                        candidateOffers.add("Azuro" to out.azuroDecimalOdds)
                    }
                    if (BookmakerVenue.POLYMARKET in settings.enabledVenues && out.polymarketDecimalOdds != null) {
                        val slipAdj = out.polymarketDecimalOdds / (1.0 + settings.polymarketSlippagePercent / 100.0)
                        candidateOffers.add("Polymarket" to slipAdj)
                    }
                    val soft = out.bestSoftOdds
                    if (soft != null) {
                        val isCloudbet = out.bestSoftBookmakerKey.equals("cloudbet", true) ||
                            out.bestSoftBookmaker.orEmpty().contains("cloudbet", true)
                        if ((isCloudbet && BookmakerVenue.CLOUDBET in settings.enabledVenues) || settings.includeEuOddsApiSoftBooks) {
                            candidateOffers.add((out.bestSoftBookmaker ?: "EU Soft") to soft)
                        }
                    }
                    val best = candidateOffers.maxByOrNull { it.second } ?: return@forEach
                    val ev = (out.fairProbability * best.second - 1.0) * 100.0
                    if (ev >= minEvPercent) {
                        alerts.add(
                            "+${String.format(Locale.US, "%.1f", ev)}% EV: ${card.matchTitle} · ${out.name} " +
                                "@ ${String.format(Locale.US, "%.2f", best.second)} (${best.first})"
                        )
                    }
                }
            }
        }
        alerts
    }

    private fun buildMatchCard(
        entity: CachedEventEntity,
        devigMethod: DevigMethod,
        snapshotsByKey: Map<String, List<OddsSnapshotEntity>>,
        polyCards: List<PolymarketEventCard>,
        liveInfo: LiveMatchInfo?,
        isPinned: Boolean,
        azuroCards: List<AzuroMarketCard> = _azuroMarkets.value
    ): MatchOddsCard {
        val bookmakers = runCatching {
            json.decodeFromString<List<OddsBookmakerDto>>(entity.rawBookmakersJson)
        }.getOrDefault(emptyList())

        val primarySharp = selectPrimarySharpBookmaker(bookmakers) ?: bookmakers.firstOrNull()
        val primarySharpTitle = primarySharp?.title ?: entity.sharpSourceName
        val matchedPoly = findMatchingPolymarket(entity.homeTeam, entity.awayTeam, polyCards)
        val matchedAzuro = azuroCards.firstOrNull { az ->
            teamsMatchQuery(entity.homeTeam, entity.awayTeam, normalizeTeamString(az.title))
        }
        val liveAzuroOutcomes = matchedAzuro?.takeIf { it.isLiveAzuroFeed }?.outcomes.orEmpty()

        val marketLines = mutableListOf<MarketLine>()
        val sharpBookSet = mutableSetOf<String>()

        primarySharp?.markets?.forEach { primaryMarket ->
            val grouped = if (primaryMarket.key == "h2h") {
                listOf(primaryMarket.outcomes)
            } else {
                primaryMarket.outcomes
                    .groupBy { it.description ?: it.point?.let { p -> kotlin.math.abs(p).toString() } ?: "main" }
                    .values.toList()
            }

            grouped.forEach { outcomeGroup ->
                if (outcomeGroup.size < 2) return@forEach

                val alignedQuotes = mutableListOf<BookmakerMarketQuote>()
                bookmakers.forEach { book ->
                    val matchingMarket = book.markets.firstOrNull { it.key == primaryMarket.key } ?: return@forEach
                    val alignedOdds = outcomeGroup.map { target ->
                        matchingMarket.outcomes.firstOrNull { cand ->
                            cand.name.equals(target.name, ignoreCase = true) &&
                                cand.point == target.point &&
                                cand.description == target.description
                        }?.price
                    }
                    if (alignedOdds.all { it != null && it > 1.001 }) {
                        val updatedMs = (matchingMarket.lastUpdate ?: book.lastUpdate)?.let { ts ->
                            runCatching { Instant.parse(ts).toEpochMilli() }.getOrNull()
                        }
                        alignedQuotes.add(
                            BookmakerMarketQuote(
                                bookmakerKey = book.key,
                                bookmakerTitle = book.title,
                                rawOdds = alignedOdds.filterNotNull(),
                                lastUpdateEpochMs = updatedMs
                            )
                        )
                    }
                }

                val consensus = if (alignedQuotes.isNotEmpty()) {
                    SharpConsensusEngine.computeConsensus(
                        quotes = alignedQuotes,
                        method = devigMethod,
                        commenceTimeEpochMs = entity.commenceTimeEpochMs
                    )
                } else {
                    SharpConsensusEngine.computeConsensus(
                        quotes = listOf(BookmakerMarketQuote(primarySharp.key, primarySharpTitle, outcomeGroup.map { it.price.coerceAtLeast(1.01) })),
                        method = devigMethod,
                        commenceTimeEpochMs = entity.commenceTimeEpochMs
                    )
                }
                sharpBookSet.addAll(consensus.contributors)

                val mappedOutcomes = outcomeGroup.mapIndexed { idx, out ->
                    val outKey = formatOutcomeKey(out.name, out.point, out.description)
                    val snapList = snapshotsByKey["${entity.eventId}|${primaryMarket.key}|$outKey"].orEmpty()
                    val prevSnap = snapList
                        .dropLast(1)
                        .lastOrNull { kotlin.math.abs(it.rawOdds - out.price) >= 0.01 }
                        ?: snapList.firstOrNull { kotlin.math.abs(it.rawOdds - out.price) >= 0.01 }
                    val prevOdds = prevSnap?.rawOdds
                    val steamVelocityPctPerHour = if (prevSnap != null && prevSnap.rawOdds > 1.01) {
                        val elapsedHours = ((entity.fetchedAtEpochMs - prevSnap.recordedAtEpochMs) / 3_600_000.0).coerceAtLeast(0.15)
                        val dropPct = ((prevSnap.rawOdds - out.price) / prevSnap.rawOdds) * 100.0
                        if (dropPct > 0.5) dropPct / elapsedHours else null
                    } else null

                    // Filter out US-only books so Croatian/EU users only see accessible soft/crypto quotes
                    var bestSoftOdds: Double? = null
                    var bestSoftBook: String? = null
                    var bestSoftBookKey: String? = null
                    bookmakers
                        .filter { it.key != primarySharp.key && it.key.lowercase() !in usOnlySoftBookKeys }
                        .forEach { otherBook ->
                            otherBook.markets.firstOrNull { it.key == primaryMarket.key }?.outcomes?.firstOrNull { cand ->
                                cand.name.equals(out.name, ignoreCase = true) &&
                                    cand.point == out.point &&
                                    cand.description == out.description
                            }?.let { cand ->
                                if (cand.price > (bestSoftOdds ?: 0.0)) {
                                    bestSoftOdds = cand.price
                                    bestSoftBook = otherBook.title
                                    bestSoftBookKey = otherBook.key
                                }
                            }
                        }

                    val polyMatch = matchedPoly?.outcomes?.firstOrNull { po ->
                        val outNorm = normalizeTeamString(out.name)
                        val poNorm = normalizeTeamString(po.label)
                        outNorm.contains(poNorm) || poNorm.contains(outNorm) || tokensOverlap(outNorm, poNorm)
                    }

                    val azuroMatch = matchAzuroOutcome(
                        marketKey = primaryMarket.key,
                        outcomeName = out.name,
                        point = out.point,
                        azuroOutcomes = liveAzuroOutcomes
                    )

                    val displayName = buildString {
                        if (!out.description.isNullOrBlank()) append("${out.description} ")
                        append(out.name)
                        if (out.point != null) {
                            val sign = if (out.point > 0 && primaryMarket.key == "spreads") "+" else ""
                            append(" ($sign${out.point})")
                        }
                    }

                    OutcomeOdds(
                        name = displayName,
                        point = out.point,
                        sharpRawOdds = out.price,
                        sharpBookmaker = primarySharpTitle,
                        fairProbability = consensus.fairProbabilities[idx],
                        fairDecimalOdds = consensus.fairDecimalOdds[idx],
                        previousSharpOdds = prevOdds,
                        bestSoftOdds = bestSoftOdds,
                        bestSoftBookmaker = bestSoftBook,
                        bestSoftBookmakerKey = bestSoftBookKey,
                        polymarketPrice = polyMatch?.effectiveFillPrice,
                        polymarketDecimalOdds = polyMatch?.effectiveFillDecimalOdds,
                        azuroDecimalOdds = azuroMatch?.decimalOdds,
                        azuroOutcomeId = azuroMatch?.outcomeId,
                        azuroConditionId = azuroMatch?.conditionId,
                        consensusConfidence = consensus.confidenceScore,
                        consensusDispersionStdDev = consensus.dispersionStdDev,
                        steamVelocityPctPerHour = steamVelocityPctPerHour,
                        sharpContributors = consensus.contributors
                    )
                }

                marketLines.add(
                    MarketLine(
                        marketKey = primaryMarket.key,
                        marketLabel = formatMarketLabel(primaryMarket.key),
                        outcomes = mappedOutcomes,
                        overroundPercent = consensus.weightedOverroundPercent,
                        devigMethod = devigMethod,
                        consensusConfidence = consensus.confidenceScore,
                        consensusDispersionStdDev = consensus.dispersionStdDev,
                        sharpSourcesLabel = consensus.contributors.take(3).joinToString(" + ")
                    )
                )
            }
        }

        // Phase 2: Auto-derive BTTS & Double Chance fair lines via league-calibrated Dixon-Coles
        // whenever live Azuro quotes exist for those markets (0 extra API calls -> surfaces +EV in TopPicks!)
        val sportType = runCatching { SportType.valueOf(entity.sport) }.getOrDefault(SportType.FOOTBALL)
        if (sportType == SportType.FOOTBALL && liveAzuroOutcomes.isNotEmpty()) {
            val h2h3 = marketLines.firstOrNull { it.marketKey == "h2h" && it.outcomes.size == 3 }
            if (h2h3 != null) {
                val homeOut = h2h3.outcomes.firstOrNull { it.name.contains(entity.homeTeam, true) } ?: h2h3.outcomes[0]
                val drawOut = h2h3.outcomes.firstOrNull { it.name.contains("draw", true) || it.name.equals("x", true) } ?: h2h3.outcomes[1]
                val awayOut = h2h3.outcomes.firstOrNull { it.name.contains(entity.awayTeam, true) } ?: h2h3.outcomes[2]
                val pOver25 = marketLines.firstOrNull { m -> m.marketKey == "totals" && m.outcomes.any { it.point == 2.5 } }
                    ?.outcomes?.firstOrNull { it.name.contains("over", true) && it.point == 2.5 }?.fairProbability

                val derived = PoissonDerivedOddsEngine.deriveFrom1x2AndTotals(
                    pHome = homeOut.fairProbability,
                    pDraw = drawOut.fairProbability,
                    pAway = awayOut.fairProbability,
                    pOver25 = pOver25,
                    leagueName = entity.leagueName
                )
                val derivedConf = (h2h3.consensusConfidence * 0.90).coerceIn(0.45, 0.92)

                // BTTS on Azuro (outcomeIds 27 / 28)
                val azBttsYes = liveAzuroOutcomes.firstOrNull { it.outcomeId == "27" || normalizeTeamString(it.label).contains("btts yes") }
                val azBttsNo = liveAzuroOutcomes.firstOrNull { it.outcomeId == "28" || normalizeTeamString(it.label).contains("btts no") }
                if (azBttsYes != null || azBttsNo != null) {
                    val bttsOutcomes = listOf(
                        OutcomeOdds(
                            name = "BTTS Yes",
                            sharpRawOdds = derived.bttsYesFairOdds,
                            sharpBookmaker = "Dixon-Coles (${derived.calibratedLeagueLabel})",
                            fairProbability = 1.0 / derived.bttsYesFairOdds,
                            fairDecimalOdds = derived.bttsYesFairOdds,
                            azuroDecimalOdds = azBttsYes?.decimalOdds,
                            azuroOutcomeId = azBttsYes?.outcomeId,
                            azuroConditionId = azBttsYes?.conditionId,
                            consensusConfidence = derivedConf,
                            consensusDispersionStdDev = h2h3.consensusDispersionStdDev
                        ),
                        OutcomeOdds(
                            name = "BTTS No",
                            sharpRawOdds = derived.bttsNoFairOdds,
                            sharpBookmaker = "Dixon-Coles (${derived.calibratedLeagueLabel})",
                            fairProbability = 1.0 / derived.bttsNoFairOdds,
                            fairDecimalOdds = derived.bttsNoFairOdds,
                            azuroDecimalOdds = azBttsNo?.decimalOdds,
                            azuroOutcomeId = azBttsNo?.outcomeId,
                            azuroConditionId = azBttsNo?.conditionId,
                            consensusConfidence = derivedConf,
                            consensusDispersionStdDev = h2h3.consensusDispersionStdDev
                        )
                    )
                    marketLines.add(
                        MarketLine(
                            marketKey = "derived_btts",
                            marketLabel = "BTTS (Poisson)",
                            outcomes = bttsOutcomes,
                            overroundPercent = h2h3.overroundPercent,
                            devigMethod = devigMethod,
                            consensusConfidence = derivedConf,
                            consensusDispersionStdDev = h2h3.consensusDispersionStdDev,
                            sharpSourcesLabel = "Dixon-Coles · ${h2h3.sharpSourcesLabel}"
                        )
                    )
                }

                // Double Chance on Azuro (outcomeIds 10001 / 10002 / 10003)
                val az1x = liveAzuroOutcomes.firstOrNull { it.outcomeId == "10001" || normalizeTeamString(it.label) == "1x" }
                val az12 = liveAzuroOutcomes.firstOrNull { it.outcomeId == "10002" || normalizeTeamString(it.label) == "12" }
                val azX2 = liveAzuroOutcomes.firstOrNull { it.outcomeId == "10003" || normalizeTeamString(it.label) == "x2" }
                if (az1x != null || az12 != null || azX2 != null) {
                    val dcOutcomes = listOf(
                        OutcomeOdds(
                            name = "1X (Home/Draw)",
                            sharpRawOdds = derived.doubleChance1XFairOdds,
                            sharpBookmaker = "Dixon-Coles",
                            fairProbability = 1.0 / derived.doubleChance1XFairOdds,
                            fairDecimalOdds = derived.doubleChance1XFairOdds,
                            azuroDecimalOdds = az1x?.decimalOdds,
                            azuroOutcomeId = az1x?.outcomeId,
                            azuroConditionId = az1x?.conditionId,
                            consensusConfidence = derivedConf,
                            consensusDispersionStdDev = h2h3.consensusDispersionStdDev
                        ),
                        OutcomeOdds(
                            name = "X2 (Draw/Away)",
                            sharpRawOdds = derived.doubleChanceX2FairOdds,
                            sharpBookmaker = "Dixon-Coles",
                            fairProbability = 1.0 / derived.doubleChanceX2FairOdds,
                            fairDecimalOdds = derived.doubleChanceX2FairOdds,
                            azuroDecimalOdds = azX2?.decimalOdds,
                            azuroOutcomeId = azX2?.outcomeId,
                            azuroConditionId = azX2?.conditionId,
                            consensusConfidence = derivedConf,
                            consensusDispersionStdDev = h2h3.consensusDispersionStdDev
                        ),
                        OutcomeOdds(
                            name = "12 (No Draw)",
                            sharpRawOdds = derived.doubleChance12FairOdds,
                            sharpBookmaker = "Dixon-Coles",
                            fairProbability = 1.0 / derived.doubleChance12FairOdds,
                            fairDecimalOdds = derived.doubleChance12FairOdds,
                            azuroDecimalOdds = az12?.decimalOdds,
                            azuroOutcomeId = az12?.outcomeId,
                            azuroConditionId = az12?.conditionId,
                            consensusConfidence = derivedConf,
                            consensusDispersionStdDev = h2h3.consensusDispersionStdDev
                        )
                    )
                    marketLines.add(
                        MarketLine(
                            marketKey = "derived_dc",
                            marketLabel = "Double Chance (Poisson)",
                            outcomes = dcOutcomes,
                            overroundPercent = h2h3.overroundPercent,
                            devigMethod = devigMethod,
                            consensusConfidence = derivedConf,
                            consensusDispersionStdDev = h2h3.consensusDispersionStdDev,
                            sharpSourcesLabel = "Dixon-Coles · ${h2h3.sharpSourcesLabel}"
                        )
                    )
                }
            }
        }

        val polyArbPct = computeCrossVenueArbPercent(marketLines, matchedPoly, matchedAzuro)
        val sharpHeaderLabel = if (sharpBookSet.size > 1) {
            sharpBookSet.take(2).joinToString(" + ")
        } else {
            primarySharpTitle
        }

        // Build Multi-Book Odds Matrix (H2H) with >2.5% Outlier detection (excluding US-only books)
        val h2hConsensus = marketLines.firstOrNull { it.marketKey == "h2h" }
        val matrixRows = if (h2hConsensus != null) {
            val rows = mutableListOf<BookmakerMatrixRow>()
            bookmakers
                .filter { it.key.lowercase() !in usOnlySoftBookKeys }
                .forEach { bk ->
                val bkH2h = bk.markets.firstOrNull { it.key == "h2h" } ?: return@forEach
                val aligned = h2hConsensus.outcomes.map { target ->
                    bkH2h.outcomes.firstOrNull { it.name.equals(target.name, ignoreCase = true) }?.price ?: 0.0
                }
                if (aligned.any { it > 1.0 }) {
                    val bestEv = aligned.mapIndexed { idx, odd ->
                        if (odd > 1.0) (h2hConsensus.outcomes[idx].fairProbability * odd - 1.0) * 100.0 else -100.0
                    }.maxOrNull() ?: -100.0
                    rows.add(
                        BookmakerMatrixRow(
                            bookmakerName = bk.title.ifBlank { bk.key },
                            isSharp = SharpConsensusEngine.isSharpBookmaker(bk.key),
                            outcomeOdds = aligned,
                            bestEvVsConsensusPercent = bestEv,
                            hasOutlier = bestEv >= 2.5
                        )
                    )
                }
            }
            if (matchedPoly != null) {
                val polyAligned = h2hConsensus.outcomes.map { it.polymarketDecimalOdds ?: 0.0 }
                if (polyAligned.any { it > 1.0 }) {
                    val bestEv = polyAligned.mapIndexed { idx, odd ->
                        if (odd > 1.0) (h2hConsensus.outcomes[idx].fairProbability * odd - 1.0) * 100.0 else -100.0
                    }.maxOrNull() ?: -100.0
                    rows.add(BookmakerMatrixRow("Polymarket CLOB", false, polyAligned, bestEv, bestEv >= 2.5))
                }
            }
            if (matchedAzuro != null && matchedAzuro.isLiveAzuroFeed) {
                val azAligned = h2hConsensus.outcomes.map { it.azuroDecimalOdds ?: 0.0 }
                if (azAligned.any { it > 1.0 }) {
                    val bestEv = azAligned.mapIndexed { idx, odd ->
                        if (odd > 1.0) (h2hConsensus.outcomes[idx].fairProbability * odd - 1.0) * 100.0 else -100.0
                    }.maxOrNull() ?: -100.0
                    rows.add(BookmakerMatrixRow("Azuro Polygon (0%)", false, azAligned, bestEv, bestEv >= 2.5))
                }
            }
            rows.sortedByDescending { it.bestEvVsConsensusPercent }
        } else {
            emptyList()
        }

        return MatchOddsCard(
            eventId = entity.eventId,
            sport = runCatching { SportType.valueOf(entity.sport) }.getOrDefault(SportType.FOOTBALL),
            leagueName = entity.leagueName,
            homeTeam = entity.homeTeam,
            awayTeam = entity.awayTeam,
            commenceTimeEpochMs = entity.commenceTimeEpochMs,
            fetchedAtEpochMs = entity.fetchedAtEpochMs,
            isPropOrNiche = entity.isPropOrNiche,
            sharpSourceName = sharpHeaderLabel,
            markets = marketLines,
            matchedPolymarket = matchedPoly,
            matchedAzuro = matchedAzuro,
            polymarketArbPercent = polyArbPct,
            liveInfo = liveInfo,
            isPinned = isPinned,
            bookmakerMatrix = matrixRows
        )
    }

    private fun matchAzuroOutcome(
        marketKey: String,
        outcomeName: String,
        point: Double?,
        azuroOutcomes: List<com.betterplacebet.domain.model.AzuroOutcome>
    ): com.betterplacebet.domain.model.AzuroOutcome? {
        if (azuroOutcomes.isEmpty()) return null
        val outNorm = normalizeTeamString(outcomeName)
        return when (marketKey) {
            "h2h" -> {
                if (outNorm == "draw" || outNorm == "tie" || outNorm == "x") {
                    azuroOutcomes.firstOrNull {
                        val lbl = normalizeTeamString(it.label)
                        lbl.contains("draw") || lbl == "x" || it.outcomeId == "30" || it.outcomeId == "2"
                    }
                } else {
                    azuroOutcomes.firstOrNull { ao ->
                        val aoNorm = normalizeTeamString(ao.label)
                        aoNorm.isNotBlank() &&
                            !aoNorm.contains("draw") &&
                            !aoNorm.contains("over") &&
                            !aoNorm.contains("under") &&
                            !aoNorm.contains("btts") &&
                            (outNorm.contains(aoNorm) || aoNorm.contains(outNorm) || tokensOverlap(outNorm, aoNorm))
                    }
                }
            }
            "totals" -> {
                if (point == 2.5) {
                    val isOver = outNorm.contains("over")
                    val isUnder = outNorm.contains("under")
                    azuroOutcomes.firstOrNull { ao ->
                        val lbl = normalizeTeamString(ao.label)
                        (isOver && (ao.outcomeId == "21" || (lbl.contains("over") && lbl.contains("2 5")))) ||
                            (isUnder && (ao.outcomeId == "22" || (lbl.contains("under") && lbl.contains("2 5"))))
                    }
                } else null
            }
            else -> null
        }
    }

    /**
     * Detects 2-way AND 3-way cross-venue arbitrages across Polymarket, Azuro Live, and Sharp/EU quotes.
     */
    private fun computeCrossVenueArbPercent(
        markets: List<MarketLine>,
        poly: PolymarketEventCard?,
        azuro: AzuroMarketCard?
    ): Double? {
        if (poly == null && (azuro == null || !azuro.isLiveAzuroFeed)) return null
        var bestArb: Double? = null
        for (market in markets) {
            if (market.outcomes.size !in 2..3) continue
            // Require at least one leg to come from Polymarket or live Azuro to qualify as cross-venue crypto arb
            val hasCryptoLeg = market.outcomes.any { it.polymarketDecimalOdds != null || it.azuroDecimalOdds != null }
            if (!hasCryptoLeg) continue

            var invSum = 0.0
            var valid = true
            for (o in market.outcomes) {
                val bestOdd = maxOf(
                    o.sharpRawOdds,
                    o.bestSoftOdds ?: 0.0,
                    o.polymarketDecimalOdds ?: 0.0,
                    o.azuroDecimalOdds ?: 0.0
                )
                if (bestOdd <= 1.01) {
                    valid = false
                    break
                }
                invSum += 1.0 / bestOdd
            }
            if (valid && invSum < 0.997) {
                val arbPct = ((1.0 / invSum) - 1.0) * 100.0
                if (bestArb == null || arbPct > bestArb) {
                    bestArb = arbPct
                }
            }
        }
        return bestArb
    }

    private fun findMatchingPolymarket(
        homeTeam: String,
        awayTeam: String,
        polyCards: List<PolymarketEventCard>
    ): PolymarketEventCard? {
        return polyCards.firstOrNull { poly ->
            val hay = normalizeTeamString("${poly.title} ${poly.question}")
            teamsMatchQuery(homeTeam, awayTeam, hay)
        }
    }

    private fun teamsMatchQuery(homeTeam: String, awayTeam: String, queryNorm: String): Boolean {
        val hVariants = expandAliases(homeTeam)
        val aVariants = expandAliases(awayTeam)
        val hHit = hVariants.any { v -> v.length >= 4 && queryNorm.contains(v) }
        val aHit = aVariants.any { v -> v.length >= 4 && queryNorm.contains(v) }
        return hHit && aHit
    }

    private fun expandAliases(team: String): List<String> {
        val norm = normalizeTeamString(team)
        val result = mutableSetOf(norm)
        norm.split(" ").filter { it.length >= 4 }.forEach { result.add(it) }
        teamAliases.forEach { (canonical, aliases) ->
            if (norm.contains(canonical) || aliases.any { norm.contains(it) }) {
                result.add(canonical)
                result.addAll(aliases)
            }
        }
        return result.toList()
    }

    private fun normalizeTeamString(raw: String): String =
        raw.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun tokensOverlap(a: String, b: String): Boolean {
        val ta = a.split(" ").filter { it.length >= 4 }.toSet()
        val tb = b.split(" ").filter { it.length >= 4 }.toSet()
        return ta.isNotEmpty() && tb.isNotEmpty() && ta.intersect(tb).isNotEmpty()
    }

    private fun findHomeOutcome(outcomes: List<OutcomeOdds>, homeTeam: String): OutcomeOdds? {
        val homeNorm = normalizeTeamString(homeTeam)
        return outcomes.firstOrNull { out ->
            val outNorm = normalizeTeamString(out.name)
            outNorm != "draw" && outNorm != "x" &&
                (outNorm.contains(homeNorm) || homeNorm.contains(outNorm) || tokensOverlap(outNorm, homeNorm))
        } ?: outcomes.firstOrNull { !it.name.contains("draw", true) && !it.name.equals("x", true) }
    }

    private fun selectPrimarySharpBookmaker(bookmakers: List<OddsBookmakerDto>): OddsBookmakerDto? {
        for (key in sharpPriority) {
            bookmakers.firstOrNull { it.key.equals(key, ignoreCase = true) }?.let { return it }
        }
        return bookmakers.firstOrNull()
    }

    private fun mapPolymarketEntity(entity: CachedPolymarketEntity): PolymarketEventCard? {
        val outcomes = runCatching {
            json.decodeFromString<List<PolymarketOutcome>>(entity.outcomesJson)
        }.getOrNull() ?: return null
        return PolymarketEventCard(
            id = entity.id,
            slug = entity.slug,
            title = entity.title,
            question = entity.question,
            sportGuess = entity.sportGuess?.let { runCatching { SportType.valueOf(it) }.getOrNull() },
            endDateEpochMs = entity.endDateEpochMs,
            volumeUsd = entity.volumeUsd,
            liquidityUsd = entity.liquidityUsd,
            outcomes = outcomes,
            fetchedAtEpochMs = entity.fetchedAtEpochMs
        )
    }

    private fun parseStringList(element: JsonElement?): List<String> {
        if (element == null) return emptyList()
        return when (element) {
            is JsonArray -> element.mapNotNull { it.jsonPrimitive.contentOrNull }
            is JsonPrimitive -> {
                val raw = element.contentOrNull ?: return emptyList()
                runCatching {
                    json.parseToJsonElement(raw).jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }
                }.getOrDefault(emptyList())
            }
            else -> emptyList()
        }
    }

    private fun guessSportFromText(text: String): SportType? {
        val lower = text.lowercase()
        return SportType.entries.firstOrNull { sport ->
            sport.polymarketKeywords.any { kw -> lower.contains(kw) }
        }
    }

    private fun formatOutcomeKey(name: String, point: Double?, description: String?): String =
        "${description.orEmpty()}|$name|${point ?: ""}"

    private fun formatMarketLabel(key: String): String = when (key) {
        "h2h" -> "Moneyline / 1X2"
        "spreads" -> "Spread / Handicap"
        "totals" -> "Totals (O/U)"
        "player_points" -> "Player Points"
        "player_rebounds" -> "Player Rebounds"
        "player_assists" -> "Player Assists"
        "player_threes" -> "Player 3-Pointers"
        "player_shots_on_goal" -> "Shots on Goal"
        "player_shots_on_target" -> "Shots on Target"
        "player_goal_scorer_anytime" -> "Anytime Goalscorer"
        "player_pass_yds" -> "Passing Yards"
        "player_rush_yds" -> "Rushing Yards"
        "player_reception_yds" -> "Receiving Yards"
        "player_anytime_td" -> "Anytime TD"
        else -> key.replace("_", " ").replaceFirstChar { it.uppercase() }
    }
}
