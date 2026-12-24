package com.betterplacebet.data

import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.remote.ai.AiSlipOcrParser
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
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
}
