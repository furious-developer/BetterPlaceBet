package com.betterplacebet.data.remote

import java.math.BigInteger
import java.security.SecureRandom

/**
 * Pure-Kotlin TweetNaCl compatible X25519 + HSalsa20 + XSalsa20-Poly1305 + Base58 codec
 * used exclusively for Phantom Wallet's official mobile deep-link connect encryption
 * (https://phantom.com/ul/v1/connect -> betterplacebet://phantom-connect).
 *
 * Uses ONLY an ephemeral dApp transport keypair; NEVER accesses or stores user wallet private keys.
 */
object PhantomCryptoBox {

    private const val BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val BASE58_INDEXES = IntArray(128) { -1 }.apply {
        BASE58_ALPHABET.forEachIndexed { idx, ch -> this[ch.code] = idx }
    }

    data class KeyPair(val publicKey: ByteArray, val secretKey: ByteArray)

    fun generateEphemeralKeyPair(): KeyPair {
        val sk = ByteArray(32)
        SecureRandom().nextBytes(sk)
        val pk = scalarMultBase(sk)
        return KeyPair(publicKey = pk, secretKey = sk)
    }

    fun computeSharedSecret(theirPublicKey: ByteArray, mySecretKey: ByteArray): ByteArray {
        require(theirPublicKey.size == 32 && mySecretKey.size == 32) { "X25519 keys must be 32 bytes" }
        val q = scalarMult(mySecretKey, theirPublicKey)
        val zeros = ByteArray(16)
        return hsalsa20(zeros, q, SIGMA)
    }

    fun seal(plaintext: ByteArray, nonce: ByteArray, sharedSecret: ByteArray): ByteArray {
        require(nonce.size == 24 && sharedSecret.size == 32)
        val subKey = hsalsa20(nonce.copyOfRange(0, 16), sharedSecret, SIGMA)
        val streamNonce = nonce.copyOfRange(16, 24)
        val padded = ByteArray(32 + plaintext.size)
        System.arraycopy(plaintext, 0, padded, 32, plaintext.size)
        val encrypted = salsa20Xor(padded, streamNonce, subKey)
        val polyKey = encrypted.copyOfRange(0, 32)
        val cipher = encrypted.copyOfRange(32, encrypted.size)
        val tag = poly1305Mac(cipher, polyKey)
        return tag + cipher
    }

    fun open(ciphertextWithTag: ByteArray, nonce: ByteArray, sharedSecret: ByteArray): ByteArray? {
        if (ciphertextWithTag.size < 16 || nonce.size != 24 || sharedSecret.size != 32) return null
        val subKey = hsalsa20(nonce.copyOfRange(0, 16), sharedSecret, SIGMA)
        val streamNonce = nonce.copyOfRange(16, 24)
        val firstBlock = salsa20Xor(ByteArray(32), streamNonce, subKey)
        val tag = ciphertextWithTag.copyOfRange(0, 16)
        val cipher = ciphertextWithTag.copyOfRange(16, ciphertextWithTag.size)
        val expectedTag = poly1305Mac(cipher, firstBlock)
        if (!constantTimeEquals(tag, expectedTag)) return null

        val paddedCipher = ByteArray(32 + cipher.size)
        System.arraycopy(cipher, 0, paddedCipher, 32, cipher.size)
        val decryptedPadded = salsa20Xor(paddedCipher, streamNonce, subKey)
        return decryptedPadded.copyOfRange(32, decryptedPadded.size)
    }

    fun base58Encode(input: ByteArray): String {
        if (input.isEmpty()) return ""
        var zeros = 0
        while (zeros < input.size && input[zeros].toInt() == 0) zeros++
        var num = BigInteger(1, input)
        val sb = StringBuilder()
        val fiftyEight = BigInteger.valueOf(58)
        while (num > BigInteger.ZERO) {
            val divRem = num.divideAndRemainder(fiftyEight)
            num = divRem[0]
            sb.append(BASE58_ALPHABET[divRem[1].toInt()])
        }
        repeat(zeros) { sb.append('1') }
        return sb.reverse().toString()
    }

    fun base58Decode(input: String): ByteArray {
        if (input.isEmpty()) return ByteArray(0)
        var zeros = 0
        while (zeros < input.length && input[zeros] == '1') zeros++
        var num = BigInteger.ZERO
        val fiftyEight = BigInteger.valueOf(58)
        for (ch in input) {
            val idx = if (ch.code < 128) BASE58_INDEXES[ch.code] else -1
            require(idx >= 0) { "Invalid Base58 character '$ch'" }
            num = num.multiply(fiftyEight).add(BigInteger.valueOf(idx.toLong()))
        }
        val raw = if (num == BigInteger.ZERO) ByteArray(0) else {
            val bytes = num.toByteArray()
            if (bytes.isNotEmpty() && bytes[0].toInt() == 0) bytes.copyOfRange(1, bytes.size) else bytes
        }
        return ByteArray(zeros) + raw
    }

    private val SIGMA = byteArrayOf(
        'e'.code.toByte(), 'x'.code.toByte(), 'p'.code.toByte(), 'a'.code.toByte(),
        'n'.code.toByte(), 'd'.code.toByte(), ' '.code.toByte(), '3'.code.toByte(),
        '2'.code.toByte(), '-'.code.toByte(), 'b'.code.toByte(), 'y'.code.toByte(),
        't'.code.toByte(), 'e'.code.toByte(), ' '.code.toByte(), 'k'.code.toByte()
    )

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
        return diff == 0
    }

    // --- X25519 (RFC 7748 Montgomery Ladder over GF(2^255 - 19)) ---
    private val P_25519 = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val A24 = BigInteger.valueOf(121665)

    private fun scalarMultBase(scalar: ByteArray): ByteArray {
        val basePoint = ByteArray(32).apply { this[0] = 9 }
        return scalarMult(scalar, basePoint)
    }

    private fun scalarMult(scalar: ByteArray, uBytes: ByteArray): ByteArray {
        val k = scalar.copyOf(32)
        k[0] = (k[0].toInt() and 248).toByte()
        k[31] = ((k[31].toInt() and 127) or 64).toByte()

        val u = decodeLittleEndian255(uBytes)
        var x1 = u
        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = u
        var z3 = BigInteger.ONE
        var swap = 0

        for (t in 254 downTo 0) {
            val kt = (k[t ushr 3].toInt() ushr (t and 7)) and 1
            swap = swap xor kt
            if (swap != 0) {
                val tx = x2; x2 = x3; x3 = tx
                val tz = z2; z2 = z3; z3 = tz
            }
            swap = kt

            val a = x2.add(z2).mod(P_25519)
            val aa = a.multiply(a).mod(P_25519)
            val b = x2.subtract(z2).mod(P_25519)
            val bb = b.multiply(b).mod(P_25519)
            val e = aa.subtract(bb).mod(P_25519)
            val c = x3.add(z3).mod(P_25519)
            val d = x3.subtract(z3).mod(P_25519)
            val da = d.multiply(a).mod(P_25519)
            val cb = c.multiply(b).mod(P_25519)
            x3 = da.add(cb).mod(P_25519).let { it.multiply(it).mod(P_25519) }
            z3 = x1.multiply(da.subtract(cb).mod(P_25519).let { it.multiply(it).mod(P_25519) }).mod(P_25519)
            x2 = aa.multiply(bb).mod(P_25519)
            z2 = e.multiply(aa.add(A24.multiply(e).mod(P_25519)).mod(P_25519)).mod(P_25519)
        }
        if (swap != 0) {
            val tx = x2; x2 = x3; x3 = tx
            val tz = z2; z2 = z3; z3 = tz
        }
        val res = x2.multiply(z2.modPow(P_25519.subtract(BigInteger.TWO), P_25519)).mod(P_25519)
        return encodeLittleEndian256(res)
    }

    private fun decodeLittleEndian255(bytes: ByteArray): BigInteger {
        val copy = bytes.copyOf(32)
        copy[31] = (copy[31].toInt() and 127).toByte()
        return BigInteger(1, copy.reversedArray()).mod(P_25519)
    }

    private fun encodeLittleEndian256(v: BigInteger): ByteArray {
        val be = v.toByteArray()
        val out = ByteArray(32)
        var j = 0
        for (i in be.size - 1 downTo 0) {
            if (j < 32) out[j++] = be[i]
        }
        return out
    }

    // --- HSalsa20 & Salsa20 ---
    private fun load32Le(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or
            ((b[off + 1].toInt() and 0xff) shl 8) or
            ((b[off + 2].toInt() and 0xff) shl 16) or
            ((b[off + 3].toInt() and 0xff) shl 24)

    private fun store32Le(out: ByteArray, off: Int, v: Int) {
        out[off] = (v and 0xff).toByte()
        out[off + 1] = ((v ushr 8) and 0xff).toByte()
        out[off + 2] = ((v ushr 16) and 0xff).toByte()
        out[off + 3] = ((v ushr 24) and 0xff).toByte()
    }

    private fun rotl32(v: Int, c: Int): Int = (v shl c) or (v ushr (32 - c))

    private fun salsa20Core(input: ByteArray, key: ByteArray, c: ByteArray, hsalsa: Boolean): ByteArray {
        val x = IntArray(16)
        x[0] = load32Le(c, 0)
        x[1] = load32Le(key, 0)
        x[2] = load32Le(key, 4)
        x[3] = load32Le(key, 8)
        x[4] = load32Le(key, 12)
        x[5] = load32Le(c, 4)
        x[6] = load32Le(input, 0)
        x[7] = load32Le(input, 4)
        x[8] = load32Le(input, 8)
        x[9] = load32Le(input, 12)
        x[10] = load32Le(c, 8)
        x[11] = load32Le(key, 16)
        x[12] = load32Le(key, 20)
        x[13] = load32Le(key, 24)
        x[14] = load32Le(key, 28)
        x[15] = load32Le(c, 12)

        val j = x.copyOf()
        repeat(10) {
            x[4] = x[4] xor rotl32(x[0] + x[12], 7)
            x[8] = x[8] xor rotl32(x[4] + x[0], 9)
            x[12] = x[12] xor rotl32(x[8] + x[4], 13)
            x[0] = x[0] xor rotl32(x[12] + x[8], 18)

            x[9] = x[9] xor rotl32(x[5] + x[1], 7)
            x[13] = x[13] xor rotl32(x[9] + x[5], 9)
            x[1] = x[1] xor rotl32(x[13] + x[9], 13)
            x[5] = x[5] xor rotl32(x[1] + x[13], 18)

            x[14] = x[14] xor rotl32(x[10] + x[6], 7)
            x[2] = x[2] xor rotl32(x[14] + x[10], 9)
            x[6] = x[6] xor rotl32(x[2] + x[14], 13)
            x[10] = x[10] xor rotl32(x[6] + x[2], 18)

            x[3] = x[3] xor rotl32(x[15] + x[11], 7)
            x[7] = x[7] xor rotl32(x[3] + x[15], 9)
            x[11] = x[11] xor rotl32(x[7] + x[3], 13)
            x[15] = x[15] xor rotl32(x[11] + x[7], 18)

            x[1] = x[1] xor rotl32(x[0] + x[3], 7)
            x[2] = x[2] xor rotl32(x[1] + x[0], 9)
            x[3] = x[3] xor rotl32(x[2] + x[1], 13)
            x[0] = x[0] xor rotl32(x[3] + x[2], 18)

            x[6] = x[6] xor rotl32(x[5] + x[4], 7)
            x[7] = x[7] xor rotl32(x[6] + x[5], 9)
            x[4] = x[4] xor rotl32(x[7] + x[6], 13)
            x[5] = x[5] xor rotl32(x[4] + x[7], 18)

            x[11] = x[11] xor rotl32(x[10] + x[9], 7)
            x[8] = x[8] xor rotl32(x[11] + x[10], 9)
            x[9] = x[9] xor rotl32(x[8] + x[11], 13)
            x[10] = x[10] xor rotl32(x[9] + x[8], 18)

            x[12] = x[12] xor rotl32(x[15] + x[14], 7)
            x[13] = x[13] xor rotl32(x[12] + x[15], 9)
            x[14] = x[14] xor rotl32(x[13] + x[12], 13)
            x[15] = x[15] xor rotl32(x[14] + x[13], 18)
        }

        if (hsalsa) {
            val out = ByteArray(32)
            store32Le(out, 0, x[0])
            store32Le(out, 4, x[5])
            store32Le(out, 8, x[10])
            store32Le(out, 12, x[15])
            store32Le(out, 16, x[6])
            store32Le(out, 20, x[7])
            store32Le(out, 24, x[8])
            store32Le(out, 28, x[9])
            return out
        }

        val out = ByteArray(64)
        for (i in 0 until 16) {
            store32Le(out, i * 4, x[i] + j[i])
        }
        return out
    }

    private fun hsalsa20(nonce16: ByteArray, key32: ByteArray, c: ByteArray): ByteArray =
        salsa20Core(nonce16, key32, c, hsalsa = true)

    private fun salsa20Xor(message: ByteArray, nonce8: ByteArray, key32: ByteArray): ByteArray {
        val out = ByteArray(message.size)
        val counter = ByteArray(16)
        System.arraycopy(nonce8, 0, counter, 0, 8)
        var offset = 0
        while (offset < message.size) {
            val block = salsa20Core(counter, key32, SIGMA, hsalsa = false)
            val chunk = minOf(64, message.size - offset)
            for (i in 0 until chunk) {
                out[offset + i] = (message[offset + i].toInt() xor block[i].toInt()).toByte()
            }
            offset += chunk
            // Increment 64-bit little-endian block counter at bytes 8..15
            var carry = 1
            for (i in 8 until 16) {
                val sum = (counter[i].toInt() and 0xff) + carry
                counter[i] = (sum and 0xff).toByte()
                carry = sum ushr 8
                if (carry == 0) break
            }
        }
        return out
    }

    // --- Poly1305 ---
    private val P_1305 = BigInteger.ONE.shiftLeft(130).subtract(BigInteger.valueOf(5))

    private fun poly1305Mac(msg: ByteArray, key32: ByteArray): ByteArray {
        val rBytes = key32.copyOfRange(0, 16)
        rBytes[3] = (rBytes[3].toInt() and 15).toByte()
        rBytes[7] = (rBytes[7].toInt() and 15).toByte()
        rBytes[11] = (rBytes[11].toInt() and 15).toByte()
        rBytes[15] = (rBytes[15].toInt() and 15).toByte()
        rBytes[4] = (rBytes[4].toInt() and 252).toByte()
        rBytes[8] = (rBytes[8].toInt() and 252).toByte()
        rBytes[12] = (rBytes[12].toInt() and 252).toByte()

        val r = BigInteger(1, rBytes.reversedArray())
        val s = BigInteger(1, key32.copyOfRange(16, 32).reversedArray())
        var acc = BigInteger.ZERO

        var off = 0
        while (off < msg.size) {
            val len = minOf(16, msg.size - off)
            val block = ByteArray(len + 1)
            System.arraycopy(msg, off, block, 0, len)
            block[len] = 1
            val n = BigInteger(1, block.reversedArray())
            acc = acc.add(n).multiply(r).mod(P_1305)
            off += len
        }
        val tagVal = acc.add(s)
        val be = tagVal.toByteArray()
        val out = ByteArray(16)
        var j = 0
        for (i in be.size - 1 downTo 0) {
            if (j < 16) out[j++] = be[i]
        }
        return out
    }
}
