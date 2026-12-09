package com.pulsecity.app

import com.funkatronics.encoders.Base58
import com.pulsecity.app.data.requestJson
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.math.BigDecimal
import java.util.Base64

internal object MemoTransaction {
    private val memoProgram = Base58.decode("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr")
    private const val SIGNATURE_BYTES = 64

    fun text(token: String?): String =
        if (token == null) "Pulse City: I own this district" else "Pulse City: visited $token"

    suspend fun build(chain: String, address: String, token: String?): ByteArray = withContext(Dispatchers.IO) {
        val rpc = when (chain) {
            "solana:devnet" -> "https://api.devnet.solana.com"
            "solana:mainnet" -> "https://api.mainnet-beta.solana.com"
            else -> error("Unsupported Solana network.")
        }
        val options = JSONObject().put("commitment", "confirmed")
        coroutineScope {
            val balance = async { readLamports(rpc, "getBalance", JSONArray().put(address).put(options)) }
            val blockhash = rpcResult(rpc, "getLatestBlockhash", JSONArray().put(options))
                .optJSONObject("value")?.optString("blockhash")?.takeIf(String::isNotBlank)
                ?: throw IOException("Solana did not return a recent blockhash.")
            val payload = encode(Base58.decode(address), Base58.decode(blockhash), text(token).encodeToByteArray())
            val message = payload.copyOfRange(1 + SIGNATURE_BYTES, payload.size)
            val fee = readLamports(rpc, "getFeeForMessage", JSONArray().put(Base64.getEncoder().encodeToString(message)).put(options))
            if (balance.await() < fee) {
                val sol = BigDecimal.valueOf(fee, 9).stripTrailingZeros().toPlainString()
                val network = if (chain == "solana:mainnet") "Mainnet" else "Devnet"
                throw IOException("This wallet has insufficient SOL on $network for the $sol SOL memo fee. No memo was submitted.")
            }
            payload
        }
    }

    private fun readLamports(rpc: String, method: String, params: JSONArray): Long =
        rpcResult(rpc, method, params).optLong("value", -1L).takeIf { it >= 0L }
            ?: throw IOException("Solana did not return the memo fee or wallet balance. Try again.")

    private fun rpcResult(rpc: String, method: String, params: JSONArray): JSONObject {
        val request = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params)
        val response = try {
            requestJson(rpc, request).body
        } catch (error: IOException) {
            throw IOException("Could not check the memo with Solana RPC. Try again.", error)
        } catch (error: JSONException) {
            throw IOException("Solana returned an unreadable response. Try again.", error)
        }
        return response.optJSONObject("result")
            ?: throw IOException("Solana RPC could not prepare the memo. Try again.")
    }

    internal fun encode(payer: ByteArray, blockhash: ByteArray, memo: ByteArray): ByteArray {
        require(payer.size == 32 && blockhash.size == 32 && memoProgram.size == 32)
        require(memo.size in 1..127)
        return ByteArrayOutputStream().apply {
            write(1) // One signature slot, filled by the wallet.
            write(ByteArray(SIGNATURE_BYTES))
            write(byteArrayOf(1, 0, 1)) // Required signer, read-only signers, read-only unsigned accounts.
            write(2)
            write(payer)
            write(memoProgram)
            write(blockhash)
            write(1) // Instruction count.
            write(1) // Memo program account index.
            write(1) // Signer account count in the memo instruction.
            write(0) // Fee payer also signs the memo.
            write(memo.size)
            write(memo)
        }.toByteArray()
    }
}
