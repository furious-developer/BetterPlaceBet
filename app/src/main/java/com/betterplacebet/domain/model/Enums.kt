package com.betterplacebet.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class LeagueOption(
    val apiKey: String,
    val shortLabel: String,
    val displayName: String,
    val espnPath: String = "",
    val isNicheOrSecondary: Boolean = false
)

@Serializable
enum class TimeHorizonFilter(val label: String, val hoursWindow: Long?) {
    LIVE("LIVE", 0L),
    HOURS_24("24h", 24L),
    DAYS_3("3d", 72L),
    DAYS_7("7d", 168L),
    ALL("All", null)
}

@Serializable
enum class SportType(
    val displayName: String,
    val shortCode: String,
    val oddsApiKey: String,
    val nicheOddsApiKey: String,
    val playerPropMarkets: String,
    val polymarketKeywords: List<String>,
    val leagues: List<LeagueOption>
) {
    FOOTBALL(
        displayName = "Football",
        shortCode = "SOC",
        oddsApiKey = "soccer_epl",
        nicheOddsApiKey = "soccer_croatia_hnl",
        playerPropMarkets = "player_goal_scorer_anytime,player_shots_on_target",
        polymarketKeywords = listOf("soccer", "football", "premier league", "champions league", "la liga", "serie a", "bundesliga", "ucl", "fifa", "hnl", "europa league"),
        leagues = listOf(
            LeagueOption("soccer_epl", "EPL", "Premier League", "soccer/eng.1"),
            LeagueOption("soccer_uefa_champs_league", "UCL", "Champions League", "soccer/uefa.champions"),
            LeagueOption("soccer_spain_la_liga", "La Liga", "La Liga", "soccer/esp.1"),
            LeagueOption("soccer_italy_serie_a", "Serie A", "Serie A", "soccer/ita.1"),
            LeagueOption("soccer_germany_bundesliga", "Bundes", "Bundesliga", "soccer/ger.1"),
            LeagueOption("soccer_croatia_hnl", "HNL", "SuperSport HNL", "soccer/cro.1", isNicheOrSecondary = true)
        )
    ),
    NBA(
        displayName = "NBA",
        shortCode = "NBA",
        oddsApiKey = "basketball_nba",
        nicheOddsApiKey = "basketball_euroleague",
        playerPropMarkets = "player_points,player_rebounds,player_assists,player_threes",
        polymarketKeywords = listOf("nba", "basketball", "lakers", "celtics", "knicks", "nuggets", "warriors", "bucks", "euroleague"),
        leagues = listOf(
            LeagueOption("basketball_nba", "NBA", "NBA", "basketball/nba"),
            LeagueOption("basketball_euroleague", "EuroL", "EuroLeague", "basketball/eur.euroleague", isNicheOrSecondary = true)
        )
    ),
    NHL(
        displayName = "NHL",
        shortCode = "NHL",
        oddsApiKey = "icehockey_nhl",
        nicheOddsApiKey = "icehockey_sweden_hockey_league",
        playerPropMarkets = "player_points,player_shots_on_goal,player_goal_scorer_anytime",
        polymarketKeywords = listOf("nhl", "hockey", "stanley cup", "oilers", "panthers", "bruins", "maple leafs"),
        leagues = listOf(
            LeagueOption("icehockey_nhl", "NHL", "NHL", "hockey/nhl"),
            LeagueOption("icehockey_sweden_hockey_league", "SHL", "Sweden SHL", "hockey/nhl", isNicheOrSecondary = true)
        )
    ),
    NFL(
        displayName = "NFL",
        shortCode = "NFL",
        oddsApiKey = "americanfootball_nfl",
        nicheOddsApiKey = "americanfootball_ncaaf",
        playerPropMarkets = "player_pass_yds,player_rush_yds,player_reception_yds,player_anytime_td",
        polymarketKeywords = listOf("nfl", "super bowl", "chiefs", "eagles", "bills", "ravens", "49ers", "touchdown"),
        leagues = listOf(
            LeagueOption("americanfootball_nfl", "NFL", "NFL", "football/nfl"),
            LeagueOption("americanfootball_ncaaf", "NCAAF", "NCAA Football", "football/college-football", isNicheOrSecondary = true)
        )
    ),
    TENNIS(
        displayName = "Tennis",
        shortCode = "TEN",
        oddsApiKey = "tennis_atp_french_open",
        nicheOddsApiKey = "tennis_wta_french_open",
        playerPropMarkets = "h2h,spreads,totals",
        polymarketKeywords = listOf("tennis", "atp", "wta", "wimbledon", "us open", "australian open", "roland garros", "djokovic", "alcaraz", "sinner"),
        leagues = listOf(
            LeagueOption("tennis_atp_french_open", "ATP", "ATP Tour", "tennis/atp"),
            LeagueOption("tennis_wta_french_open", "WTA", "WTA Tour", "tennis/wta", isNicheOrSecondary = true)
        )
    )
}

@Serializable
enum class MarketFilter(val label: String) {
    MAIN_LINES("Main Lines"),
    PLAYER_PROPS_NICHE("Props & Niche")
}

@Serializable
enum class SourceFilter(val label: String) {
    ALL("All Venues"),
    SHARP_API("Sharp API"),
    POLYMARKET("Polymarket"),
    AZURO("Azuro Web3")
}

@Serializable
enum class DevigMethod(val label: String, val shortDescription: String) {
    MULTIPLICATIVE("Multiplicative", "Proportional vig removal — fast baseline for balanced 50/50 lines."),
    POWER("Power", "Solves sum(p^k)=1 — reduces favorite-longshot bias on skewed lines & props."),
    SHIN("Shin", "Models insider trading fraction z — gold standard for sharp 2-way/3-way markets.")
}

@Serializable
enum class BookmakerVenue(
    val displayName: String,
    val shortCode: String,
    val isCroatianDomestic: Boolean,
    val defaultMtEnabled: Boolean,
    val defaultTaxEnabled: Boolean,
    val isCrypto: Boolean,
    val currencyLabel: String
) {
    SUPERSPORT("SuperSport", "SS", true, true, true, false, "EUR"),
    FAVBET("Favbet", "FB", true, true, true, false, "EUR"),
    ROOBET("Roobet", "ROO", false, false, false, true, "EUR/USDC"),
    CLOUDBET("Cloudbet", "CLB", false, false, false, true, "EUR/USDC"),
    POLYMARKET("Polymarket", "POLY", false, false, false, true, "USDC"),
    AZURO("Azuro", "AZR", false, false, false, true, "USDT (Polygon)")
}

@Serializable
enum class VenuePreset(
    val label: String,
    val venue: BookmakerVenue,
    val applyMt: Boolean,
    val applyTax: Boolean
) {
    SS_STANDARD("SS (MT+Tax)", BookmakerVenue.SUPERSPORT, true, true),
    SS_NO_MT("SS (0% MT)", BookmakerVenue.SUPERSPORT, false, true),
    FB_STANDARD("Favbet (MT+Tax)", BookmakerVenue.FAVBET, true, true),
    FB_NO_MT("Favbet (0% MT)", BookmakerVenue.FAVBET, false, true),
    ROOBET("Roobet 0%", BookmakerVenue.ROOBET, false, false),
    CLOUDBET("Cloudbet 0%", BookmakerVenue.CLOUDBET, false, false),
    POLYMARKET("Polymarket", BookmakerVenue.POLYMARKET, false, false),
    AZURO("Azuro 0%", BookmakerVenue.AZURO, false, false)
}

@Serializable
enum class BetStatus(val label: String) {
    PENDING("Pending"),
    WON("Won"),
    LOST("Lost"),
    VOID("Void")
}

@Serializable
enum class AiProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultChatModel: String,
    val defaultVisionModel: String,
    val supportsWebSearch: Boolean,
    val supportsVision: Boolean,
    val suggestedModels: List<String>
) {
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultChatModel = "gemini-2.5-flash",
        defaultVisionModel = "gemini-2.5-flash",
        supportsWebSearch = true,
        supportsVision = true,
        suggestedModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultChatModel = "gpt-4o-mini",
        defaultVisionModel = "gpt-4o",
        supportsWebSearch = true,
        supportsVision = true,
        suggestedModels = listOf("gpt-4o-mini", "gpt-4o", "gpt-4o-search-preview", "gpt-4o-mini-search-preview")
    ),
    ANTHROPIC(
        displayName = "Anthropic Claude",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultChatModel = "claude-sonnet-4-5",
        defaultVisionModel = "claude-sonnet-4-5",
        supportsWebSearch = false,
        supportsVision = true,
        suggestedModels = listOf("claude-sonnet-4-5", "claude-3-5-haiku-latest", "claude-3-5-sonnet-latest")
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultChatModel = "google/gemini-2.5-flash",
        defaultVisionModel = "openai/gpt-4o-mini",
        supportsWebSearch = false,
        supportsVision = true,
        suggestedModels = listOf("google/gemini-2.5-flash", "openai/gpt-4o-mini", "anthropic/claude-3.5-sonnet", "deepseek/deepseek-chat")
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultChatModel = "llama-3.3-70b-versatile",
        defaultVisionModel = "llama-3.2-90b-vision-preview",
        supportsWebSearch = false,
        supportsVision = true,
        suggestedModels = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "llama-3.2-90b-vision-preview")
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultChatModel = "deepseek-chat",
        defaultVisionModel = "deepseek-chat",
        supportsWebSearch = false,
        supportsVision = false,
        suggestedModels = listOf("deepseek-chat", "deepseek-reasoner")
    ),
    CUSTOM(
        displayName = "Custom OpenAI-Compatible",
        defaultBaseUrl = "https://api.example.com/v1",
        defaultChatModel = "custom-model",
        defaultVisionModel = "custom-vision-model",
        supportsWebSearch = false,
        supportsVision = true,
        suggestedModels = emptyList()
    )
}
