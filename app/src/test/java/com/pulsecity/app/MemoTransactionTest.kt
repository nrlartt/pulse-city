package com.pulsecity.app

import com.funkatronics.encoders.Base58
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.ByteBuffer

class MemoTransactionTest {
    @Test fun encodesOnlyAnUnsignedMemoWithTheConnectedAccountAsFeePayer() {
        val feePayer = ByteArray(32) { (it + 1).toByte() }
        val blockhash = ByteArray(32) { (128 + it).toByte() }
        val memo = "Pulse City • İstanbul".encodeToByteArray()
        val transaction = ByteBuffer.wrap(MemoTransaction.encode(feePayer, blockhash, memo))

        assertEquals("Signature count", 1, transaction.readUnsignedByte())
        assertArrayEquals("Empty signature slot", ByteArray(64), transaction.readBytes(64))
        assertEquals("Legacy header, one required signer", 1, transaction.readUnsignedByte())
        assertEquals("The fee payer is writable", 0, transaction.readUnsignedByte())
        assertEquals("One read-only unsigned account", 1, transaction.readUnsignedByte())
        assertEquals("Only the fee payer and Memo program", 2, transaction.readUnsignedByte())
        assertArrayEquals(feePayer, transaction.readBytes(32))
        assertEquals("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr", Base58.encodeToString(transaction.readBytes(32)))
        assertArrayEquals(blockhash, transaction.readBytes(32))
        assertEquals("Only one instruction", 1, transaction.readUnsignedByte())
        assertEquals("The instruction invokes the Memo program", 1, transaction.readUnsignedByte())
        assertEquals("Only one instruction account", 1, transaction.readUnsignedByte())
        assertEquals("The fee payer signs the memo", 0, transaction.readUnsignedByte())
        assertEquals("UTF-8 length", memo.size, transaction.readUnsignedByte())
        assertArrayEquals(memo, transaction.readBytes(memo.size))
        assertFalse("No trailing transaction bytes", transaction.hasRemaining())
    }

    @Test fun rejectsMalformedAddressesAndMemoLengths() {
        val account = ByteArray(32)
        val memo = "Pulse City".encodeToByteArray()

        assertThrows(IllegalArgumentException::class.java) { MemoTransaction.encode(ByteArray(31), account, memo) }
        assertThrows(IllegalArgumentException::class.java) { MemoTransaction.encode(account, ByteArray(33), memo) }
        assertThrows(IllegalArgumentException::class.java) { MemoTransaction.encode(account, account, ByteArray(0)) }
        assertThrows(IllegalArgumentException::class.java) { MemoTransaction.encode(account, account, ByteArray(128)) }
    }

    private fun ByteBuffer.readUnsignedByte(): Int = get().toInt() and 0xff

    private fun ByteBuffer.readBytes(count: Int): ByteArray = ByteArray(count).also { get(it) }
}
