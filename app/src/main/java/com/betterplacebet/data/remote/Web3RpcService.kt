package com.betterplacebet.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

data class PolygonBalanceSnapshot(
    val usdcBalance: Double,
    val usdtBalance: Double,
    val polBalance: Double
)

data class SolanaBalanceSnapshot(
    val solBalance: Double,
    val usdcBalance: Double
)

data class LiveEurFxRates(
    val usdcToEur: Double,
    val usdtToEur: Double,
    val solToEur: Double,
    val polToEur: Double
)

/**
 * Strictly READ-ONLY public Web3 RPC + Live CoinGecko FX client for Polygon (Polymarket USDC,
 * Azuro Polygon USDT, POL) and Solana (Phantom SOL, SPL USDC). Never touches private keys.
 */
class Web3RpcService(
    private val okHttpClient: OkHttpClient,
    private val json: Json
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val polygonRpcs = listOf(
        "https://polygon-bor-rpc.publicnode.com",
        "https://polygon-rpc.com",
        "https://1rpc.io/matic"
    )
    private val solanaRpcs = listOf(
        "https://api.mainnet-beta.solana.com",
        "https://solana-rpc.publicnode.com"
    )

    companion object {
        private const val POLYGON_USDC_E = "0x2791Bca1f2de4661ED88A30C99A7a9449Aa84174"
        private const val POLYGON_USDC_NATIVE = "0x3c499c542cEF5E3811e1192ce70d8cC03d5c3359"
        private const val POLYGON_USDT = "0xc2132D05D31c914a87C6611C10748AEb04B58e8F" // Azuro Polygon betting currency
        private const val SOLANA_USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        private const val ERC20_BALANCE_OF_SELECTOR = "0x70a08231"
        private const val COINGECKO_FX_URL =
            "https://api.coingecko.com/api/v3/simple/price?ids=solana,polygon-ecosystem-token,tether,usd-coin&vs_currencies=eur"
    }

    suspend fun fetchLiveEurFxRates(): Result<LiveEurFxRates> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(COINGECKO_FX_URL)
                .get()
                .header("Accept", "application/json")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("CoinGecko FX HTTP ${resp.code}")
                val root = json.parseToJsonElement(raw).jsonObject
                val sol = root["solana"]?.jsonObject?.get("eur")?.jsonPrimitive?.doubleOrNull ?: 57.0
                val pol = root["polygon-ecosystem-token"]?.jsonObject?.get("eur")?.jsonPrimitive?.doubleOrNull ?: 0.06
                val usdt = root["tether"]?.jsonObject?.get("eur")?.jsonPrimitive?.doubleOrNull ?: 0.93
                val usdc = root["usd-coin"]?.jsonObject?.get("eur")?.jsonPrimitive?.doubleOrNull ?: 0.93
                LiveEurFxRates(usdcToEur = usdc, usdtToEur = usdt, solToEur = sol, polToEur = pol)
            }
        }
    }

    suspend fun fetchPolygonBalances(publicAddress: String): Result<PolygonBalanceSnapshot> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanAddr = publicAddress.trim().lowercase()
                require(cleanAddr.startsWith("0x") && cleanAddr.length == 42) {
                    "Invalid Polygon public address."
                }
                val paddedAddr = cleanAddr.removePrefix("0x").padStart(64, '0')
                val callData = ERC20_BALANCE_OF_SELECTOR + paddedAddr

                var lastError: Throwable? = null
                for (rpcUrl in polygonRpcs) {
                    try {
                        val polHex = evmRpcCall(rpcUrl, "eth_getBalance") {
                            add(kotlinx.serialization.json.JsonPrimitive(cleanAddr))
                            add(kotlinx.serialization.json.JsonPrimitive("latest"))
                        }
                        val usdcEHex = evmRpcCall(rpcUrl, "eth_call") {
                            add(buildJsonObject {
                                put("to", POLYGON_USDC_E)
                                put("data", callData)
                            })
                            add(kotlinx.serialization.json.JsonPrimitive("latest"))
                        }
                        val usdcNativeHex = evmRpcCall(rpcUrl, "eth_call") {
                            add(buildJsonObject {
                                put("to", POLYGON_USDC_NATIVE)
                                put("data", callData)
                            })
                            add(kotlinx.serialization.json.JsonPrimitive("latest"))
                        }
                        val usdtHex = evmRpcCall(rpcUrl, "eth_call") {
                            add(buildJsonObject {
                                put("to", POLYGON_USDT)
                                put("data", callData)
                            })
                            add(kotlinx.serialization.json.JsonPrimitive("latest"))
                        }

                        val pol = hexWeiToDecimal(polHex, 18)
                        val usdc = hexWeiToDecimal(usdcEHex, 6) + hexWeiToDecimal(usdcNativeHex, 6)
                        val usdt = hexWeiToDecimal(usdtHex, 6)
                        return@runCatching PolygonBalanceSnapshot(usdcBalance = usdc, usdtBalance = usdt, polBalance = pol)
                    } catch (e: Throwable) {
                        lastError = e
                    }
                }
                throw lastError ?: IllegalStateException("All Polygon RPC endpoints failed.")
            }
        }

    suspend fun fetchSolanaBalances(publicAddress: String): Result<SolanaBalanceSnapshot> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanAddr = publicAddress.trim()
                require(cleanAddr.length in 32..44) { "Invalid Solana public address." }

                var lastError: Throwable? = null
                for (rpcUrl in solanaRpcs) {
                    try {
                        val solBody = buildJsonObject {
                            put("jsonrpc", "2.0")
                            put("id", 1)
                            put("method", "getBalance")
                            put("params", buildJsonArray {
                                add(kotlinx.serialization.json.JsonPrimitive(cleanAddr))
                            })
                        }.toString()
                        val solResp = postJsonRpc(rpcUrl, solBody)
                        val lamports = solResp["result"]?.jsonObject?.get("value")?.jsonPrimitive?.longOrNull ?: 0L
                        val solBalance = lamports.toDouble() / 1_000_000_000.0

                        val usdcBody = buildJsonObject {
                            put("jsonrpc", "2.0")
                            put("id", 2)
                            put("method", "getTokenAccountsByOwner")
                            put("params", buildJsonArray {
                                add(kotlinx.serialization.json.JsonPrimitive(cleanAddr))
                                add(buildJsonObject { put("mint", SOLANA_USDC_MINT) })
                                add(buildJsonObject { put("encoding", "jsonParsed") })
                            })
                        }.toString()
                        val usdcResp = postJsonRpc(rpcUrl, usdcBody)
                        val accounts = usdcResp["result"]?.jsonObject?.get("value")?.jsonArray ?: emptyList()
                        var totalUsdc = 0.0
                        for (acc in accounts) {
                            val uiAmt = acc.jsonObject["account"]?.jsonObject
                                ?.get("data")?.jsonObject
                                ?.get("parsed")?.jsonObject
                                ?.get("info")?.jsonObject
                                ?.get("tokenAmount")?.jsonObject
                                ?.get("uiAmount")?.jsonPrimitive?.doubleOrNull ?: 0.0
                            totalUsdc += uiAmt
                        }
                        return@runCatching SolanaBalanceSnapshot(solBalance = solBalance, usdcBalance = totalUsdc)
                    } catch (e: Throwable) {
                        lastError = e
                    }
                }
                throw lastError ?: IllegalStateException("All Solana RPC endpoints failed.")
            }
        }

    private fun evmRpcCall(
        rpcUrl: String,
        method: String,
        paramsBuilder: kotlinx.serialization.json.JsonArrayBuilder.() -> Unit
    ): String {
        val payload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", method)
            put("params", buildJsonArray(paramsBuilder))
        }.toString()
        val obj = postJsonRpc(rpcUrl, payload)
        val err = obj["error"]
        if (err != null) error("RPC error: $err")
        return obj["result"]?.jsonPrimitive?.contentOrNull ?: "0x0"
    }

    private fun postJsonRpc(url: String, body: String): JsonObject {
        val request = Request.Builder()
            .url(url)
            .post(body.toRequestBody(jsonMediaType))
            .header("Accept", "application/json")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("HTTP ${response.code}: ${raw.take(200)}")
            }
            return json.parseToJsonElement(raw).jsonObject
        }
    }

    private fun hexWeiToDecimal(hexStr: String, decimals: Int): Double {
        val stripped = hexStr.removePrefix("0x").trim()
        if (stripped.isEmpty() || stripped == "0") return 0.0
        val bigInt = BigInteger(stripped, 16)
        val divisor = BigDecimal.TEN.pow(decimals)
        return BigDecimal(bigInt).divide(divisor, 6, RoundingMode.DOWN).toDouble()
    }
}
