package org.radiotube.ghvisualize.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.radiotube.ghvisualize.shared.android.EncryptedFile
import org.radiotube.ghvisualize.shared.android.KeystoreBox
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.phone.PairingStatus
import org.radiotube.ghvisualize.shared.phone.PhoneClient
import org.radiotube.ghvisualize.shared.phone.PhoneState
import org.radiotube.ghvisualize.shared.phone.StoredCredentials
import org.radiotube.ghvisualize.shared.phone.drafts
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.QuestionStatus
import org.radiotube.ghvisualize.shared.s3.BucketSettings
import org.radiotube.ghvisualize.shared.s3.S3Credentials
import org.radiotube.ghvisualize.shared.s3.S3Location
import org.radiotube.ghvisualize.shared.s3.S3Store
import org.radiotube.ghvisualize.shared.s3.SigV4Authorizer
import org.radiotube.ghvisualize.shared.s3.UrlConnectionTransport

/** The screens, as a back stack of routes. */
sealed interface Route {
    data object Home : Route
    data object Pairing : Route
    data object Scanner : Route
    data object Settings : Route
    data class Item(val key: String) : Route

    /** The repository status the desktop sent. */
    data object Repos : Route

    /** One repository, by its clone's path on the desktop. */
    data class Repo(val path: String) : Route

    /** The user's drafts for agents. */
    data object Drafts : Route

    /** One draft, by its id or the request that writes it. */
    data class Draft(val key: String) : Route

    /**
     * Writing: the draft [id], or a new question or task. With [request],
     * going on from what was written in that request, which the desktop
     * refused.
     */
    data class EditDraft(val id: String? = null, val request: String? = null) : Route
}

data class UiState(
    val loaded: Boolean = false,
    val state: PhoneState = PhoneState(),
    val fingerprint: String = "",
    val busy: Boolean = false,
    /** A line for the user; [error] says whether it is a failure. */
    val status: String? = null,
    val error: Boolean = false,
    /** A scanned code waiting for bucket keys (it carries none, and none are saved). */
    val pendingOffer: PairingOffer? = null,
    val lastPoll: Long? = null,
    val stack: List<Route> = listOf(Route.Home),
    /** The repositories screen lists only failing checks and conflicts. */
    val reposFailingOnly: Boolean = false,
) {
    val route: Route get() = stack.last()
}

private fun now() = System.currentTimeMillis() / 1000

/**
 * Holds the phone's state (encrypted on disk with a Keystore key), runs the
 * drop-box operations off the main thread one at a time, and polls while
 * the app is in the foreground.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val file = EncryptedFile(File(app.filesDir, "state.bin"), KeystoreBox())
    private val mutex = Mutex()
    private val client = PhoneClient(
        storeFor = { bucket, creds -> S3Store(S3Location.of(bucket), SigV4Authorizer(creds), UrlConnectionTransport(), ::now) },
        clock = ::now,
        // Also in memory: what is saved here must not be undone when the
        // operation fails later on.
        persist = { save(it); current = it },
    )
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()
    private var polling: Job? = null

    /** The state itself; read and replaced only under [mutex]. */
    private var current = PhoneState()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            mutex.withLock {
                var problem: String? = null
                val loaded = try {
                    file.read()?.let { PhoneState.decode(it) } ?: PhoneState()
                } catch (e: Exception) {
                    // E.g. the Keystore key is gone (restored to another phone): start over.
                    problem = "The saved data could not be read (${e.javaClass.simpleName}); starting fresh."
                    PhoneState()
                }
                val s = client.withIdentity(loaded)
                if (s !== loaded) save(s)
                current = s
                _ui.update {
                    it.copy(loaded = true, state = s, fingerprint = client.fingerprint(s), status = problem, error = problem != null)
                }
            }
        }
    }

    private fun save(s: PhoneState) = file.write(s.encode())

    /**
     * Run [block] on the state off the main thread, one operation at a time;
     * the new state it returns is saved and shown before the lock is released.
     */
    private suspend fun <T> locked(block: (PhoneState) -> Pair<PhoneState, T>): Result<T> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                runCatching {
                    val (next, out) = block(current)
                    if (next != current) {
                        save(next)
                        current = next
                    }
                    _ui.update { it.copy(state = next) }
                    out
                }
            }
        }

    /** An operation that changes the state; [done] is shown when it succeeds. */
    private fun op(done: String? = null, block: (PhoneState) -> PhoneState) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val result = locked { block(it) to Unit }
            _ui.update { u ->
                result.fold(
                    onSuccess = { u.copy(busy = false, status = done ?: u.status, error = if (done != null) false else u.error) },
                    onFailure = { u.copy(busy = false, status = message(it), error = true) },
                )
            }
        }
    }

    /** What went wrong, for the user. Messages here never carry keys or signed URLs. */
    private fun message(e: Throwable): String = when (e) {
        is java.net.UnknownHostException -> "No connection to the bucket (${e.message})."
        is java.io.IOException -> "Network: ${e.message ?: e.javaClass.simpleName}"
        else -> e.message ?: e.javaClass.simpleName
    }

    // Navigation

    fun open(route: Route) = _ui.update { it.copy(stack = it.stack + route) }

    fun back(): Boolean {
        if (_ui.value.stack.size <= 1) return false
        _ui.update { it.copy(stack = it.stack.dropLast(1)) }
        return true
    }

    fun clearStatus() = _ui.update { it.copy(status = null, error = false) }

    fun showFailingReposOnly(on: Boolean) = _ui.update { it.copy(reposFailingOnly = on) }

    // Pairing

    /** A scanned or pasted pairing code. */
    fun codeEntered(text: String) {
        val offer = try {
            PairingOffer.fromUri(text)
        } catch (e: Exception) {
            _ui.update { it.copy(status = e.message, error = true) }
            return
        }
        _ui.update { u -> u.copy(stack = u.stack.filter { it != Route.Scanner }.let { if (it.last() != Route.Pairing) it + Route.Pairing else it }) }
        if (offer.phoneCredentials == null && _ui.value.state.credentials == null) {
            _ui.update { it.copy(pendingOffer = offer, status = "The code carries no bucket keys: enter this phone's keys.", error = false) }
        } else {
            pair(offer, null)
        }
    }

    fun pair(offer: PairingOffer, credentials: S3Credentials?) {
        _ui.update { it.copy(pendingOffer = null) }
        op("Pairing requested. Compare the fingerprints, then trust this phone on the desktop.") { s ->
            client.pair(s, offer, credentials)
        }
        startPolling()
    }

    fun unpair() = op("Unpaired.") { client.unpair(it) }

    // Settings

    fun saveSettings(bucket: BucketSettings, accessKey: String, secretKey: String) = op("Saved.") { s ->
        S3Location.of(bucket) // check before saving
        val creds = if (accessKey.isBlank() && secretKey.isBlank()) null else StoredCredentials(accessKey.trim(), secretKey.trim())
        s.copy(bucket = bucket, credentials = creds)
    }

    fun testConnection() {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val r = locked { it to client.testConnection(it) }
            _ui.update { u ->
                r.fold({ u.copy(busy = false, status = it, error = !it.startsWith("The bucket works")) }, { u.copy(busy = false, status = message(it), error = true) })
            }
        }
    }

    // Messages

    fun poll() {
        viewModelScope.launch {
            val result = locked { s -> client.poll(s).let { it.state to it } }
            _ui.update { u ->
                result.fold(
                    onSuccess = { r ->
                        val status = when {
                            r.rejected.isNotEmpty() -> "Refused ${r.rejected.size} object(s) that did not verify: ${r.rejected.first()}"
                            r.unsent != null -> notSentYet(r.unsent!!)
                            r.notice != null -> r.notice
                            r.newItems > 0 -> "${r.newItems} new."
                            u.error -> null // an earlier failure is over
                            else -> u.status
                        }
                        u.copy(status = status, error = r.rejected.isNotEmpty() || r.unsent != null, lastPoll = now())
                    },
                    onFailure = { u.copy(status = message(it), error = true, lastPoll = now()) },
                )
            }
        }
    }

    /** Poll while the app is in the foreground: often while waiting for the desktop, then calmer. */
    fun startPolling() {
        if (polling?.isActive == true) return
        polling = viewModelScope.launch {
            while (isActive) {
                val p = _ui.value.state.pairing
                if (_ui.value.loaded && p != null) poll()
                delay(if (p?.status == PairingStatus.Requested) 5_000 else 20_000)
            }
        }
    }

    fun stopPolling() {
        polling?.cancel()
        polling = null
    }

    fun markRead(key: String) = op { client.markRead(it, key) }

    fun answer(questionId: String, status: QuestionStatus, choices: List<String>, text: String) =
        op(if (status == QuestionStatus.Declined) "Declined." else "Answer sent.") {
            client.send(it, Envelope.answer(questionId, status, choices, text))
        }

    fun reply(conversationId: String, body: String) = op("Sent.") { client.send(it, Envelope.reply(conversationId, body)) }

    fun dismiss(conversationId: String) = op("Dismissed.") { client.send(it, Envelope.dismiss(conversationId)) }

    fun sendText(body: String) = op("Sent.") { client.send(it, Envelope.text(body)) }

    // Drafts

    private fun notSentYet(e: Exception) = "Not sent yet; it is kept here and tried again. ${message(e)}"

    /** Something the user did with a draft: kept until the desktop did it. Leaves the editor. */
    fun draftAction(envelope: Envelope, replaces: String? = null) = draftOp(leaveEditor = true) { client.draftAction(it, envelope, replaces) }

    fun sendDraftActionAgain(request: String) = draftOp { client.sendDraftActionAgain(it, request) }

    fun forgetDraftAction(request: String) = op { client.forgetDraftAction(it, request) }

    /** Back from the editor, past the screen of a draft that is another one now. */
    private fun afterEditing(u: UiState): List<Route> {
        if (u.route !is Route.EditDraft) return u.stack
        val drafts = u.state.drafts()
        return u.stack.dropLast(1).dropLastWhile { it is Route.Draft && drafts.find(it.key) == null }
    }

    private fun draftOp(leaveEditor: Boolean = false, block: (PhoneState) -> Pair<PhoneState, Exception?>) {
        viewModelScope.launch {
            _ui.update { it.copy(busy = true) }
            val result = locked(block)
            _ui.update { u ->
                result.fold(
                    onSuccess = { unsent ->
                        u.copy(
                            busy = false,
                            // Until the desktop confirms it, the draft itself says that it waits.
                            status = unsent?.let(::notSentYet),
                            error = unsent != null,
                            stack = if (leaveEditor) afterEditing(u) else u.stack,
                        )
                    },
                    onFailure = { u.copy(busy = false, status = message(it), error = true) },
                )
            }
        }
    }
}
