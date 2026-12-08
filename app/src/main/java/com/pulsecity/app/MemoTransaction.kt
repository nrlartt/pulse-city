package com.pulsecity.app

import com.funkatronics.encoders.Base58
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

internal object MemoTransaction {
    private val memoProgram = Base58.decode("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr")

    suspend fun build(chain: String, address: String, token: String?): ByteArray = withContext(Dispatchers.IO) {
        val rpc = when (chain) {
            "solana:devnet" -> "https://api.devnet.solana.com"
            "solana:mainnet" -> "https://api.mainnet-beta.solana.com"
            else -> error("Unsupported Solana network.")
        }
        val connection = (URL(rpc).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        val blockhash = try {
            val request = """{"jsonrpc":"2.0","id":1,"method":"getLatestBlockhash","params":[{"commitment":"confirmed"}]}"""
            connection.outputStream.use { it.write(request.encodeToByteArray()) }
            if (connection.responseCode != 200) throw IOException("Solana RPC is busy. Try the memo again.")
            val response = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            response.optJSONObject("result")?.optJSONObject("value")?.getString("blockhash")
                ?: throw IOException("Solana did not return a recent blockhash.")
        } finally {
            connection.disconnect()
        }
        val text = if (token == null) "Pulse City: I own this district" else "Pulse City: visited $token"
        encode(Base58.decode(address), Base58.decode(blockhash), text.encodeToByteArray())
    }

    internal fun encode(payer: ByteArray, blockhash: ByteArray, memo: ByteArray): ByteArray {
        require(payer.size == 32 && blockhash.size == 32 && memoProgram.size == 32)
        require(memo.size in 1..127)
        return ByteArrayOutputStream().apply {
            write(1) // One signature slot, filled by the wallet.
            write(ByteArray(64))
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
