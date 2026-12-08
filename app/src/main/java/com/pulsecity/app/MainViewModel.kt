package com.pulsecity.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.pulsecity.app.data.CityStore
import com.pulsecity.app.data.SeekerStatus
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WalletUiState(
    val address: String? = null,
    val busy: Boolean = false,
    val seekerStatus: SeekerStatus? = null,
    val message: String? = null,
    val transaction: String? = null,
    val transactionChain: String? = null,
)

class MainViewModel(private val application: Application) : AndroidViewModel(application) {
    val store = CityStore.get(application)
    val dialogs = SeekerConnectDialogState()
    private val mutableWallet = MutableStateFlow(WalletUiState())
    val wallet = mutableWallet.asStateFlow()
    private var walletChain = store.settings.value.chain
    private var seekerConnect = adapter(walletChain)

    init {
        viewModelScope.launch {
            store.settings.map { it.chain }.distinctUntilChanged().collectLatest { chain ->
                if (walletChain != chain) {
                    walletChain = chain
                    seekerConnect = adapter(chain)
                    mutableWallet.value = WalletUiState()
                    store.clearSeeker()
                }
                seekerConnect.restore()?.accounts?.firstOrNull()?.address?.let(::connected)
            }
        }
    }

    private fun adapter(chain: String) = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Pulse City", "https://pulse-city-production.up.railway.app/", "icon.webp"),
            chain = chain,
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application, "pulsecity-mwa-$chain"),
        dialogs,
    )

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        perform {
            val account = seekerConnect.connect(host).accounts.firstOrNull()
                ?: error("The wallet returned no account.")
            connected(account.address)
            "Wallet connected."
        }
    }

    fun disconnect() = viewModelScope.launch {
        perform {
            seekerConnect.disconnect()
            store.clearSeeker()
            mutableWallet.value = WalletUiState(busy = true)
            "Wallet disconnected."
        }
    }

    fun signDistrict(host: ComponentActivity) = host.lifecycleScope.launch {
        perform {
            val address = mutableWallet.value.address ?: error("Connect a wallet first.")
            val message = store.districtMessage(address)
            val signature = seekerConnect.transact(host) { authorization ->
                require(authorization.accounts.any { it.address == address }) { "The wallet account changed. Reconnect and try again." }
                signMessages(listOf(address), listOf(message.encodeToByteArray())).single()
            }
            check(store.saveDistrictSignature(address, message, Base58.encodeToString(signature))) {
                "The district changed while signing. Sign the updated district."
            }
            "District signed."
        }
    }

    fun sendMemo(host: ComponentActivity, token: String? = null) = host.lifecycleScope.launch {
        perform {
            val address = mutableWallet.value.address ?: error("Connect a wallet first.")
            val chain = walletChain
            val payload = MemoTransaction.build(chain, address, token)
            val signature = seekerConnect.transact(host) { authorization ->
                require(authorization.accounts.any { it.address == address }) { "The wallet account changed. Reconnect and try again." }
                signAndSendTransactions(listOf(payload), null).single()
            }
            mutableWallet.update { it.copy(transaction = Base58.encodeToString(signature), transactionChain = chain) }
            "Memo submitted to ${if (chain == "solana:devnet") "devnet" else "mainnet"}."
        }
    }

    fun checkSeeker() {
        mutableWallet.value.address?.let(::connected)
    }

    private fun connected(address: String) {
        mutableWallet.update { it.copy(address = address, seekerStatus = null) }
        viewModelScope.launch {
            val chain = walletChain
            val status = store.verifySeeker(address)
            mutableWallet.update {
                if (it.address == address && chain == walletChain) it.copy(seekerStatus = status) else it
            }
        }
    }

    private suspend fun perform(action: suspend () -> String) {
        if (mutableWallet.value.busy) return
        mutableWallet.update { it.copy(busy = true, message = null) }
        try {
            val result = action()
            mutableWallet.update { it.copy(message = result) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: SeekerConnectException) {
            val message = when (failure.code) {
                SeekerConnectException.Code.NO_WALLET_FOUND -> "Install a Mobile Wallet Adapter wallet, such as Solana Mobile Fake Wallet."
                SeekerConnectException.Code.REQUEST_DECLINED,
                SeekerConnectException.Code.AUTHORIZATION_DECLINED,
                SeekerConnectException.Code.CANCELLED -> "Wallet request cancelled."
                SeekerConnectException.Code.ASSOCIATION_FAILED,
                SeekerConnectException.Code.SESSION_CLOSED -> "Wallet connection ended. Try again."
                SeekerConnectException.Code.WALLET_ERROR -> "Wallet could not complete the request. For a memo, check the account has SOL for the fee."
            }
            mutableWallet.update { it.copy(message = message) }
        } catch (failure: Exception) {
            mutableWallet.update { it.copy(message = failure.message ?: "The wallet request could not be completed.") }
        } finally {
            mutableWallet.update { it.copy(busy = false) }
        }
    }
}
