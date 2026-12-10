package com.pulsecity.app

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.pulsecity.app.data.CityStore
import com.pulsecity.app.data.SeekerAccess
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    val seekerAccess: SeekerAccess? = null,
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
    private var seekerJob: Job? = null

    init {
        viewModelScope.launch {
            store.settings.map { it.chain }.distinctUntilChanged().collectLatest { chain ->
                if (walletChain != chain) {
                    seekerJob?.cancel()
                    walletChain = chain
                    seekerConnect = adapter(chain)
                    mutableWallet.value = WalletUiState()
                    store.clearSeeker()
                }
                val restoredAddress = seekerConnect.restore()?.accounts?.firstOrNull()?.address
                if (mutableWallet.value.address == null && !mutableWallet.value.busy) {
                    if (restoredAddress == null) store.clearSeeker() else connected(restoredAddress)
                }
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
            seekerJob?.cancel()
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

    fun sendMemo(host: ComponentActivity, chain: String, token: String?) = host.lifecycleScope.launch {
        perform(memo = true) {
            val address = mutableWallet.value.address ?: error("Connect a wallet first.")
            require(chain == walletChain && chain == store.settings.value.chain) { "The wallet network changed. Review the memo again." }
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
        seekerJob?.cancel()
        val chain = walletChain
        mutableWallet.update { it.copy(address = address, seekerAccess = null) }
        seekerJob = viewModelScope.launch {
            val access = store.verifySeeker(address, chain)
            mutableWallet.update {
                if (it.address == address && chain == walletChain) it.copy(seekerAccess = access) else it
            }
        }
    }

    private suspend fun perform(memo: Boolean = false, action: suspend () -> String) {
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
                SeekerConnectException.Code.CANCELLED -> "Wallet request cancelled."
                SeekerConnectException.Code.REQUEST_DECLINED,
                SeekerConnectException.Code.AUTHORIZATION_DECLINED -> if (memo) {
                    "The wallet declined the memo. Check the reason shown in your wallet."
                } else "The wallet declined the request."
                SeekerConnectException.Code.ASSOCIATION_FAILED,
                SeekerConnectException.Code.SESSION_CLOSED -> "Wallet connection ended. Try again."
                SeekerConnectException.Code.WALLET_ERROR -> if (memo) {
                    "No memo submission was confirmed. Check the reason shown in your wallet."
                } else "The wallet could not complete the request."
            }
            mutableWallet.update { it.copy(message = message) }
        } catch (failure: Exception) {
            mutableWallet.update { it.copy(message = failure.message ?: "The wallet request could not be completed.") }
        } finally {
            mutableWallet.update { it.copy(busy = false) }
        }
    }
}
