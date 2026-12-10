package com.pulsecity.app.data

import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigInteger

enum class SeekerStatus { VERIFIED, NOT_HELD, UNAVAILABLE }

data class SeekerAccess(val sgt: SeekerStatus, val skr: SeekerStatus) {
    val unlocked: Boolean get() = sgt == SeekerStatus.VERIFIED || skr == SeekerStatus.VERIFIED

    internal fun retainingCachedProof(sgtWasVerified: Boolean, skrWasVerified: Boolean): SeekerAccess = SeekerAccess(
        sgt = sgt.withCachedVerification(sgtWasVerified),
        skr = skr.withCachedVerification(skrWasVerified),
    )

    private fun SeekerStatus.withCachedVerification(wasVerified: Boolean): SeekerStatus =
        if (this == SeekerStatus.UNAVAILABLE && wasVerified) SeekerStatus.VERIFIED else this
}

internal object SeekerVerifier {
    private const val MAINNET_RPC = "https://api.mainnet-beta.solana.com"
    private const val SPL_TOKEN = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"
    private const val TOKEN_2022 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"
    private const val SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
    private const val SGT_GROUP = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te"
    private const val BASE58_ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val groupBytes = SGT_GROUP.fold(BigInteger.ZERO) { value, character ->
        value * BigInteger.valueOf(58) + BigInteger.valueOf(BASE58_ALPHABET.indexOf(character).toLong())
    }.toByteArray().takeLast(32).toByteArray()

    suspend fun verify(walletAddress: String): SeekerAccess = coroutineScope {
        require(solanaAddress.matches(walletAddress))
        val sgt = async(Dispatchers.IO) { verifyCredential { ownsSgt(walletAddress) } }
        val skr = async(Dispatchers.IO) { verifyCredential { ownsSkr(walletAddress) } }
        SeekerAccess(sgt.await(), skr.await())
    }

    private fun verifyCredential(check: () -> Boolean): SeekerStatus = try {
        if (check()) SeekerStatus.VERIFIED else SeekerStatus.NOT_HELD
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        SeekerStatus.UNAVAILABLE
    }

    private fun ownsSgt(walletAddress: String): Boolean {
        val ownerAccounts = ownerAccounts(walletAddress, JSONObject().put("programId", TOKEN_2022))
        val mints = buildSet {
            for (index in 0 until ownerAccounts.length()) {
                val account = ownerAccounts.getJSONObject(index).getJSONObject("account")
                if (account.getString("owner") != TOKEN_2022) continue
                val info = account.tokenAccountInfo()
                val mint = info.getString("mint")
                if (info.getString("owner") == walletAddress && solanaAddress.matches(mint) &&
                    hasPositiveBalance(info.rawTokenAmount())
                ) add(mint)
            }
        }
        for (batch in mints.chunked(100)) {
            val accounts = rpc("getMultipleAccounts", JSONArray().put(JSONArray(batch)).put(rpcOptions("base64")))
            for (index in 0 until accounts.length()) {
                val account = accounts.optJSONObject(index) ?: continue
                if (account.getString("owner") != TOKEN_2022) continue
                val data = Base64.decode(account.getJSONArray("data").getString(0), Base64.DEFAULT)
                if (hasSgtExtensions(data)) return true
            }
        }
        return false
    }

    private fun ownsSkr(walletAddress: String): Boolean {
        val accounts = ownerAccounts(walletAddress, JSONObject().put("mint", SKR_MINT))
        return (0 until accounts.length()).any { index ->
            val account = accounts.getJSONObject(index).getJSONObject("account")
            val program = account.getString("owner")
            if (program != SPL_TOKEN) return@any false
            val info = account.tokenAccountInfo()
            isSkrHolding(info.getString("mint"), info.getString("owner"), walletAddress, info.rawTokenAmount())
        }
    }

    internal fun isSkrHolding(mint: String, tokenOwner: String, walletAddress: String, rawAmount: String): Boolean =
        mint == SKR_MINT && tokenOwner == walletAddress && hasPositiveBalance(rawAmount)

    private fun hasPositiveBalance(rawAmount: String): Boolean = (rawAmount.toULongOrNull() ?: 0uL) > 0uL

    private fun JSONObject.tokenAccountInfo(): JSONObject =
        getJSONObject("data").getJSONObject("parsed").getJSONObject("info")

    private fun JSONObject.rawTokenAmount(): String = getJSONObject("tokenAmount").getString("amount")

    private fun ownerAccounts(walletAddress: String, filter: JSONObject): JSONArray = rpc(
        "getTokenAccountsByOwner",
        JSONArray().put(walletAddress).put(filter).put(rpcOptions("jsonParsed")),
    )

    private fun rpcOptions(encoding: String): JSONObject =
        JSONObject().put("commitment", "confirmed").put("encoding", encoding)

    private fun rpc(method: String, params: JSONArray): JSONArray {
        val request = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params)
        val response = requestJson(MAINNET_RPC, request).body
        if (response.has("error")) throw IOException("Solana mainnet RPC returned an error")
        return response.getJSONObject("result").getJSONArray("value")
    }

    // Token-2022 TLV layout used by Solana Mobile's @solana-mobile/skr-genesis-token package.
    internal fun hasSgtExtensions(data: ByteArray): Boolean {
        val accountTypeOffset = 165
        if (data.size <= accountTypeOffset || data[accountTypeOffset].toInt() != 1) return false
        var offset = accountTypeOffset + 1
        var metadataMatches = false
        var groupMatches = false
        while (offset + 4 <= data.size) {
            val extensionType = littleEndianShort(data, offset)
            val length = littleEndianShort(data, offset + 2)
            val payload = offset + 4
            val end = payload + length
            if (extensionType == 0) break
            if (end > data.size) return false
            when {
                extensionType == 18 && length == 64 -> metadataMatches = matchesGroup(data, payload + 32)
                extensionType == 23 && length == 72 -> groupMatches = matchesGroup(data, payload + 32)
            }
            offset = end
        }
        return metadataMatches && groupMatches
    }

    private fun littleEndianShort(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 255) or ((data[offset + 1].toInt() and 255) shl 8)

    private fun matchesGroup(data: ByteArray, offset: Int): Boolean =
        groupBytes.indices.all { data[offset + it] == groupBytes[it] }
}
