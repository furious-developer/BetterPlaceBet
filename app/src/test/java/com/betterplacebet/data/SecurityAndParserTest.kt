package com.betterplacebet.data

import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.PhantomCryptoBox
import com.betterplacebet.data.remote.ai.AiSlipOcrParser
import com.betterplacebet.domain.math.TopPicksEngine
import com.betterplacebet.domain.model.AppSettings
import com.betterplacebet.domain.model.BookmakerVenue
import com.betterplacebet.domain.model.DevigMethod
import com.betterplacebet.domain.model.MarketLine
import com.betterplacebet.domain.model.MatchOddsCard
import com.betterplacebet.domain.model.OutcomeOdds
import com.betterplacebet.domain.model.SportType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityAndParserTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun publicAddressValidator_acceptsValidPublicAddresses() {
        val validPoly = "0x71C7656EC7ab88b098defB751B7401B5f6d8976F"
        val validSol = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU"
        assertTrue(SecurePreferencesManager.validatePublicAddress(validPoly, isSolana = false).isSuccess)
        assertTrue(SecurePreferencesManager.validatePublicAddress(validSol, isSolana = true).isSuccess)
    }

    @Test
    fun publicAddressValidator_blocksPrivateKeysAndSeedPhrases() {
        val privateKeyHex = "0x4c0883a69102937d6231471b5dbb6204fe5129617082792ae468d01a3f362318"
        val seedPhrase = "abandon ability able about above absent absorb abstract absurd abuse access accident"

        val pkRes = SecurePreferencesManager.validatePublicAddress(privateKeyHex, isSolana = false)
        assertTrue(pkRes.isFailure)
        assertTrue(pkRes.exceptionOrNull()?.message?.contains("SECURITY BLOCK") == true)

        val seedRes = SecurePreferencesManager.validatePublicAddress(seedPhrase, isSolana = true)
        assertTrue(seedRes.isFailure)
        assertTrue(seedRes.exceptionOrNull()?.message?.contains("SECURITY BLOCK") == true)
    }

    @Test
    fun slipOcrParser_extractsStructuredJsonFromMarkdownFence() {
        val raw = """
            ```json
            {
              "matchName": "Dinamo Zagreb vs Hajduk Split",
              "market": "1X2",
              "selection": "Dinamo Zagreb",
              "decimalOdds": 2.35,
              "detectedBookmaker": "SuperSport",
              "confidenceNote": "Clear single slip"
            }
            ```
        """.trimIndent()

        val res = AiSlipOcrParser.parse(raw, json).getOrThrow()
        assertEquals("Dinamo Zagreb vs Hajduk Split", res.matchName)
        assertEquals("SuperSport", res.detectedBookmaker)
        assertEquals(2.35, res.decimalOdds, 1e-6)
    }

    @Test
    fun slipOcrParser_extractsMultiLegBatchParlay() {
        val raw = """
            {
              "matchName": "Kombinator (3 para)",
              "market": "Parlay",
              "selection": "3 legs",
              "decimalOdds": 6.45,
              "detectedBookmaker": "Favbet",
              "legs": [
                {"matchName": "Arsenal vs Chelsea", "selection": "Arsenal", "decimalOdds": 1.85},
                {"matchName": "Dinamo vs Rijeka", "selection": "Over 2.5", "decimalOdds": 1.90},
                {"matchName": "Inter vs Milan", "selection": "BTTS Yes", "decimalOdds": 1.83}
              ]
            }
        """.trimIndent()

        val res = AiSlipOcrParser.parse(raw, json).getOrThrow()
        assertTrue(res.isMultiLegParlay)
        assertEquals(3, res.batchLegs.size)
        assertEquals(1.85, res.batchLegs[0].offeredRawOdds, 1e-6)
    }

    @Test
    fun phantomCryptoBox_x25519AndXsalsa20Poly1305Roundtrip() {
        val dappKp = PhantomCryptoBox.generateEphemeralKeyPair()
        val phantomKp = PhantomCryptoBox.generateEphemeralKeyPair()

        val secretDapp = PhantomCryptoBox.computeSharedSecret(phantomKp.publicKey, dappKp.secretKey)
        val secretPhantom = PhantomCryptoBox.computeSharedSecret(dappKp.publicKey, phantomKp.secretKey)
        assertArrayEquals(secretDapp, secretPhantom)

        val nonce = ByteArray(24) { (it * 7 + 3).toByte() }
        val payload = """{"public_key":"7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU","session":"sess_123"}""".toByteArray()
        val sealed = PhantomCryptoBox.seal(payload, nonce, secretPhantom)
        val opened = PhantomCryptoBox.open(sealed, nonce, secretDapp)

        assertNotNull(opened)
        assertEquals(payload.decodeToString(), opened!!.decodeToString())

        val b58 = PhantomCryptoBox.base58Encode(dappKp.publicKey)
        assertArrayEquals(dappKp.publicKey, PhantomCryptoBox.base58Decode(b58))
    }

    @Test
    fun topPicksEngine_ranksArbEvSteamAndCapsAt4DistinctMatches() {
        val now = System.currentTimeMillis()
        fun card(id: String, sport: SportType, title: String, out: OutcomeOdds, arb: Double? = null) = MatchOddsCard(
            eventId = id,
            sport = sport,
            leagueName = sport.displayName,
            homeTeam = title.substringBefore(" vs "),
            awayTeam = title.substringAfter(" vs "),
            commenceTimeEpochMs = now + 3600_000,
            fetchedAtEpochMs = now,
            isPropOrNiche = false,
            sharpSourceName = "Pinnacle",
            markets = listOf(MarketLine("h2h", "1X2", listOf(out), 2.5, DevigMethod.SHIN, 0.94)),
            polymarketArbPercent = arb
        )

        val matches = listOf(
            card("m1", SportType.FOOTBALL, "Arsenal vs Chelsea", OutcomeOdds("Arsenal", null, 2.00, "Pinnacle", 0.50, 2.00)),
            card("m2", SportType.NBA, "Lakers vs Celtics", OutcomeOdds("Lakers", null, 1.90, "Pinnacle", 0.52, 1.92, previousSharpOdds = 2.18)),
            card("m3", SportType.NHL, "Oilers vs Bruins", OutcomeOdds("Oilers", null, 2.10, "Pinnacle", 0.48, 2.08, bestSoftOdds = 2.28, bestSoftBookmaker = "Cloudbet")),
            card("m4", SportType.TENNIS, "Alcaraz vs Sinner", OutcomeOdds("Alcaraz", null, 2.00, "Pinnacle", 0.50, 2.00, polymarketPrice = 0.45, polymarketDecimalOdds = 2.22), arb = 2.4),
            card("m5", SportType.NFL, "Chiefs vs Bills", OutcomeOdds("Chiefs", null, 1.80, "Pinnacle", 0.55, 1.82))
        )

        val top4 = TopPicksEngine.selectTop4Picks(
            matches,
            AppSettings(enabledVenues = BookmakerVenue.entries.toSet()),
            maxCount = 4
        )
        assertEquals(4, top4.size)
        assertEquals("ARB", top4[0].badgeType)
        assertEquals("EV", top4[1].badgeType)
        assertEquals("STEAM", top4[2].badgeType)
        assertTrue(top4.all { it.reasonHr.isNotBlank() })
    }
}
