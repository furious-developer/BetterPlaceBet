package com.betterplacebet.data.remote

import android.net.Uri
import com.betterplacebet.data.local.SecurePreferencesManager
import com.betterplacebet.data.repository.WalletRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

data class WalletConnectionState(
    val metaMaskConnected: Boolean = false,
    val metaMaskAddress: String = "",
    val phantomConnected: Boolean = false,
    val phantomAddress: String = "",
    val phantomSessionActive: Boolean = false,
    val lastEventMessage: String? = null,
    val lastErrorMessage: String? = null
)

/**
 * Non-custodial Web3 Wallet Connector for MetaMask (Polygon) and Phantom (Solana / Multi-chain).
 *
 * - Phantom: Native mobile deep-link handshake (https://phantom.com/ul/v1/connect -> betterplacebet://phantom-connect)
 *   using ephemeral X25519 + XSalsa20-Poly1305 encryption.
 * - MetaMask: Launches MetaMask / Bookmaker.xyz dApp browser and connects read-only public 0x address
 *   with live Polygon USDT/USDC/POL RPC sync.
 *
 * STRICT SECURITY RULE: NEVER asks for, accepts, or stores wallet private keys or seed phrases.
 */
class Web3WalletConnector(
    private val walletRepository: WalletRepository,
    private val prefs: SecurePreferencesManager,
    private val json: Json
) {
    private var pendingPhantomKeyPair: PhantomCryptoBox.KeyPair? = null
    private var phantomSharedSecret: ByteArray? = null
    private var phantomSessionToken: String? = null

    private val _state = MutableStateFlow(
        WalletConnectionState(
            metaMaskConnected = walletRepository.walletBalances.value.polygonAddress.isNotBlank(),
            metaMaskAddress = walletRepository.walletBalances.value.polygonAddress,
            phantomConnected = walletRepository.walletBalances.value.solanaAddress.isNotBlank(),
            phantomAddress = walletRepository.walletBalances.value.solanaAddress
        )
    )
    val state: StateFlow<WalletConnectionState> = _state.asStateFlow()

    companion object {
        const val PHANTOM_REDIRECT_URI = "betterplacebet://phantom-connect"
        const val APP_URL = "https://betterplacebet.app"
    }

    /**
     * Generates an ephemeral X25519 keypair and returns the official Phantom Deep Link connect URL.
     */
    fun buildPhantomConnectUrl(): String {
        val kp = PhantomCryptoBox.generateEphemeralKeyPair()
        pendingPhantomKeyPair = kp
        val pubBase58 = PhantomCryptoBox.base58Encode(kp.publicKey)
        val secBase58 = PhantomCryptoBox.base58Encode(kp.secretKey)
        prefs.savePendingPhantomTransportKeys(pubBase58, secBase58)
        val encApp = URLEncoder.encode(APP_URL, "UTF-8")
        val encRedirect = URLEncoder.encode(PHANTOM_REDIRECT_URI, "UTF-8")
        return "https://phantom.com/ul/v1/connect" +
            "?app_url=$encApp" +
            "&dapp_encryption_public_key=$pubBase58" +
            "&redirect_link=$encRedirect" +
            "&cluster=mainnet-beta"
    }

    /**
     * Handles the incoming callback URI `betterplacebet://phantom-connect?...` returned by Phantom app.
     */
    suspend fun handleDeepLinkCallback(uri: Uri): Result<String> {
        if (uri.scheme != "betterplacebet") {
            return Result.failure(IllegalArgumentException("Unsupported callback scheme"))
        }
        if (uri.host != "phantom-connect") {
            return Result.failure(IllegalArgumentException("Unknown callback host: ${uri.host}"))
        }

        val errCode = uri.getQueryParameter("errorCode")
        val errMsg = uri.getQueryParameter("errorMessage")
        if (!errCode.isNullOrBlank() || !errMsg.isNullOrBlank()) {
            val msg = "Phantom odbio spajanje: ${errMsg ?: errCode}"
            _state.value = _state.value.copy(lastErrorMessage = msg, lastEventMessage = null)
            return Result.failure(IllegalStateException(msg))
        }

        val phantomPubB58 = uri.getQueryParameter("phantom_encryption_public_key")
        val nonceB58 = uri.getQueryParameter("nonce")
        val dataB58 = uri.getQueryParameter("data")
        val kp = pendingPhantomKeyPair ?: prefs.loadPendingPhantomTransportKeys()?.let { (pub, sec) ->
            runCatching {
                PhantomCryptoBox.KeyPair(
                    publicKey = PhantomCryptoBox.base58Decode(pub),
                    secretKey = PhantomCryptoBox.base58Decode(sec)
                )
            }.getOrNull()
        }

        if (phantomPubB58.isNullOrBlank() || nonceB58.isNullOrBlank() || dataB58.isNullOrBlank() || kp == null) {
            val msg = "Nepotpun Phantom odgovor — pokušaj ponovo spojiti Phantom."
            _state.value = _state.value.copy(lastErrorMessage = msg)
            return Result.failure(IllegalStateException(msg))
        }

        return runCatching {
            val sharedSecret = PhantomCryptoBox.computeSharedSecret(
                theirPublicKey = PhantomCryptoBox.base58Decode(phantomPubB58),
                mySecretKey = kp.secretKey
            )
            val decryptedBytes = PhantomCryptoBox.open(
                ciphertextWithTag = PhantomCryptoBox.base58Decode(dataB58),
                nonce = PhantomCryptoBox.base58Decode(nonceB58),
                sharedSecret = sharedSecret
            ) ?: error("Neuspjela dekripcija Phantom sesije.")

            val payloadObj = json.parseToJsonElement(decryptedBytes.decodeToString()).jsonObject
            val publicKey = payloadObj["public_key"]?.jsonPrimitive?.contentOrNull?.trim()
                ?: error("Phantom nije vratio public_key.")
            val session = payloadObj["session"]?.jsonPrimitive?.contentOrNull

            phantomSharedSecret = sharedSecret
            phantomSessionToken = session
            pendingPhantomKeyPair = null
            prefs.clearPendingPhantomTransportKeys()

            val existingPoly = walletRepository.walletBalances.value.polygonAddress
            walletRepository.updatePublicAddresses(existingPoly, publicKey).getOrThrow()
            walletRepository.syncOnChainBalances()

            _state.value = _state.value.copy(
                phantomConnected = true,
                phantomAddress = publicKey,
                phantomSessionActive = !session.isNullOrBlank(),
                lastEventMessage = "Phantom spojen: ${shortAddr(publicKey)} (Solana balans sinkroniziran)",
                lastErrorMessage = null
            )
            publicKey
        }.onFailure { err ->
            _state.value = _state.value.copy(lastErrorMessage = err.message ?: "Phantom greška.")
        }
    }

    /**
     * Connects MetaMask by validating a public 0x Polygon address (never private keys/seeds)
     * and immediately syncing Polygon USDT (Azuro), USDC (Polymarket), and POL balances.
     */
    suspend fun connectMetaMaskAddress(rawAddress: String): Result<String> {
        val validated = SecurePreferencesManager.validatePublicAddress(rawAddress, isSolana = false)
        if (validated.isFailure) {
            val err = validated.exceptionOrNull()!!
            _state.value = _state.value.copy(lastErrorMessage = err.message, lastEventMessage = null)
            return Result.failure(err)
        }
        val clean = validated.getOrThrow()
        if (clean.isBlank()) {
            val err = IllegalArgumentException("Unesi svoju javnu MetaMask Polygon 0x adresu.")
            _state.value = _state.value.copy(lastErrorMessage = err.message)
            return Result.failure(err)
        }
        val existingSol = walletRepository.walletBalances.value.solanaAddress
        walletRepository.updatePublicAddresses(clean, existingSol)
        walletRepository.syncOnChainBalances()
        _state.value = _state.value.copy(
            metaMaskConnected = true,
            metaMaskAddress = clean,
            lastEventMessage = "MetaMask spojen: ${shortAddr(clean)} (Polygon USDT/USDC/POL sinkroniziran)",
            lastErrorMessage = null
        )
        return Result.success(clean)
    }

    /**
     * Manual read-only Phantom Solana address connect (fallback if Phantom app isn't installed).
     */
    suspend fun connectPhantomAddressManual(rawAddress: String): Result<String> {
        val validated = SecurePreferencesManager.validatePublicAddress(rawAddress, isSolana = true)
        if (validated.isFailure) {
            val err = validated.exceptionOrNull()!!
            _state.value = _state.value.copy(lastErrorMessage = err.message, lastEventMessage = null)
            return Result.failure(err)
        }
        val clean = validated.getOrThrow()
        if (clean.isBlank()) {
            val err = IllegalArgumentException("Unesi javnu Phantom Solana adresu.")
            _state.value = _state.value.copy(lastErrorMessage = err.message)
            return Result.failure(err)
        }
        val existingPoly = walletRepository.walletBalances.value.polygonAddress
        walletRepository.updatePublicAddresses(existingPoly, clean)
        walletRepository.syncOnChainBalances()
        _state.value = _state.value.copy(
            phantomConnected = true,
            phantomAddress = clean,
            lastEventMessage = "Phantom spojen: ${shortAddr(clean)}",
            lastErrorMessage = null
        )
        return Result.success(clean)
    }

    fun disconnectMetaMask() {
        val existingSol = walletRepository.walletBalances.value.solanaAddress
        walletRepository.updatePublicAddresses("", existingSol)
        _state.value = _state.value.copy(
            metaMaskConnected = false,
            metaMaskAddress = "",
            lastEventMessage = "MetaMask odspojen.",
            lastErrorMessage = null
        )
    }

    fun disconnectPhantom() {
        val existingPoly = walletRepository.walletBalances.value.polygonAddress
        walletRepository.updatePublicAddresses(existingPoly, "")
        phantomSharedSecret = null
        phantomSessionToken = null
        pendingPhantomKeyPair = null
        prefs.clearPendingPhantomTransportKeys()
        _state.value = _state.value.copy(
            phantomConnected = false,
            phantomAddress = "",
            phantomSessionActive = false,
            lastEventMessage = "Phantom odspojen.",
            lastErrorMessage = null
        )
    }

    fun refreshStateFromPrefs() {
        val wb = walletRepository.walletBalances.value
        _state.value = _state.value.copy(
            metaMaskConnected = wb.polygonAddress.isNotBlank(),
            metaMaskAddress = wb.polygonAddress,
            phantomConnected = wb.solanaAddress.isNotBlank(),
            phantomAddress = wb.solanaAddress
        )
    }

    fun shortAddr(addr: String): String =
        if (addr.length > 12) "${addr.take(6)}...${addr.takeLast(4)}" else addr
}
