# BetterPlaceBet (Android · v4.1.0)

Quantitative **+EV, Arbitrage, Matched Betting, CLV, Live Match Center, and Non-Custodial Web3 (Polymarket & Azuro)** sports betting workbench running 100% locally on Android with zero custom backend server.

## Stack
- **Language & UI:** Kotlin 2.0, Jetpack Compose (Material 3 Carbon & Champagne Emerald 4-tab UI), Canvas charts
- **Local Persistence & Security:** Room SQLite (strictly non-destructive migrations), AES-256 `EncryptedSharedPreferences`, Samsung `BiometricPrompt`
- **Networking & DI:** Retrofit / OkHttp, Kotlinx Serialization, Coroutines, Koin, WorkManager
- **Target:** `minSdk = 26`, `targetSdk = 35`

## Key Capabilities
- **Quant Engine:** Multiplicative / Power / Shin devigging, Weighted Sharp Consensus (Pinnacle + Betfair Exchange + Cloudbet), Dixon-Coles / Bivariate Poisson derived fair odds (BTTS, Double Chance, Team Totals, Correct Score at 0 API cost), Uncertainty-Adjusted & Portfolio-Capped Fractional Kelly, Croatian 5% MT + progressive Porez na dobitak (€1,500 / €4,000 / €70,000) & Ticket-Split Optimizer, Arbitrage, Freebet/Bonus Hedge, Live Cashout vs. Manual Hedge, Parlay vs. Singles simulator, Tilt Guard stop-loss, and 1,000-path Monte Carlo + CLV statistical significance.
- **Data Feeds:** Quota-guarded The Odds API (`LIVE / 24h / 3d / 7d / All` + League Picker + local steam snapshots + zero-cost Auto-CLV), Polymarket Gamma + CLOB VWAP, free ESPN Live Scoreboard & Match Summary (scores, stats, timeline, Odds Tape Replay, Auto-Settlement), CoinGecko live EUR FX rates, and Azuro Protocol (Polygon USDT).
- **Multi-Provider BYOK AI:** Strategy-pattern adapters for Google Gemini (with Search Grounding + Vision), OpenAI, Anthropic Claude, OpenRouter, Groq, DeepSeek, and Custom OpenAI-Compatible endpoints — plus Android **Share-to-BetterPlaceBet** single & multi-leg Batch Parlay OCR.
- **Strict Non-Custodial Web3 Security:** Read-only Polygon (`USDC`, `USDT`, `POL`) & Solana (`SOL`, `USDC`) public address tracking (private keys & seed phrases are explicitly blocked) with 1-tap MetaMask & Phantom deep-link launchers for Polymarket and Azuro (`bookmaker.xyz`).

## Build & Test
```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```
