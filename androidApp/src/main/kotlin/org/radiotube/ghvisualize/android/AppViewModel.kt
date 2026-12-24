package org.radiotube.ghvisualize.android

import android.app.Application
import android.os.SystemClock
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
import kotlinx.coroutines.withContext
import org.radiotube.ghvisualize.shared.android.EncryptedFile
import org.radiotube.ghvisualize.shared.android.KeystoreBox
import org.radiotube.ghvisualize.shared.pairing.PairingOffer
import org.radiotube.ghvisualize.shared.phone.BucketAccess
import org.radiotube.ghvisualize.shared.phone.Desktop
import org.radiotube.ghvisualize.shared.phone.Phone
import org.radiotube.ghvisualize.shared.phone.PhoneClient
import org.radiotube.ghvisualize.shared.phone.PhoneState
import org.radiotube.ghvisualize.shared.phone.PollResult
import org.radiotube.ghvisualize.shared.phone.StoredCredentials
import org.radiotube.ghvisualize.shared.phone.cleanName
import org.radiotube.ghvisualize.shared.phone.drafts
import org.radiotube.ghvisualize.shared.protocol.Envelope
import org.radiotube.ghvisualize.shared.protocol.QuestionStatus
import org.radiotube.ghvisualize.shared.s3.BucketSettings
import org.radiotube.ghvisualize.shared.s3.S3Credentials
import org.radiotube.ghvisualize.shared.s3.S3Location
import org.radiotube.ghvisualize.shared.s3.S3Store
import org.radiotube.ghvisualize.shared.s3.SigV4Authorizer
import org.radiotube.ghvisualize.shared.s3.UrlConnectionTransport
import org.radiotube.ghvisualize.shared.wire.FormatException

/**
 * The screens, as a back stack of routes. Those about something of a desktop
 * mean the open one, and are left when another one opens: its ids are others.
 */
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

/** The routes that stay when another desktop opens. */
private val ANY_DESKTOP = setOf(Route.Home, Route.Pairing, Route.Scanner)

/** The last poll of a desktop: when it ended, and what went wrong, if so. */
data class Checked(val at: Long, val problem: String? = null)

data class UiState(
    val loaded: Boolean = false,
    /** Why the saved data could not be read; nothing is saved or done until the user decides. */
    val unreadable: String? = null,
    val state: PhoneState = PhoneState(),
    val fingerprint: String = "",
    /** What the running operations are for: the ids of desktops, or null for the phone itself. */
    val running: List<String?> = emptyList(),
    /** A line for the user, about the open desktop; [error] says whether it is a failure. */
    val status: String? = null,
    val error: Boolean = false,
    /** A scanned code waiting for bucket keys (it carries none, and none are saved or the saved ones did not work). */
    val pendingOffer: PairingOffer? = null,
    /** By the ids of the desktops, since the app started. */
    val checked: Map<String, Checked> = emptyMap(),
    val stack: List<Route> = listOf(Route.Home),
    /** The repositories screen lists only failing checks and conflicts. */
    val reposFailingOnly: Boolean = false,
) {
    val route: Route get() = stack.last()

    /** The open desktop, which the screens show and act on; null if none is paired. */
    val desktop: Desktop? get() = state.current

    val busy: Boolean get() = running.any { it == null || it == desktop?.id }

    /** With the new state [s]; when that opens another desktop, nothing about the one before stays on the screen. */
    fun showing(s: PhoneState): UiState =
        if (s.current?.id == desktop?.id) copy(state = s) else copy(state = s, stack = stack.filter { it in ANY_DESKTOP }, status = null, error = false)

    /**
     * With [status] about the desktop [id] or (null) the phone itself. When
     * another desktop is open by now, only a failure is shown, with the name
     * of the one it is about.
     */
    fun saying(id: String?, status: String?, error: Boolean): UiState = when {
        id == null || id == desktop?.id -> copy(status = status, error = error)
        error -> copy(status = "${state.desktop(id)?.label ?: "A desktop that was unpaired"}: $status", error = true)
        else -> this
    }
}

private fun now() = System.currentTimeMillis() / 1000

/** How often the app looks whether a desktop is due for a poll. */
private const val TICK = 5_000L

/**
 * Shows the [Phone]'s state (encrypted on disk with a Keystore key), runs the
 * drop-box operations off the main thread, and polls the desktops while the
 * app is in the foreground.
 *
 * What the user does on a desktop's screen names that desktop, so it is done
 * there even if another one is open by the time it runs.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val file = EncryptedFile(File(app.filesDir, "state.bin"), KeystoreBox())

    /** Null until the saved state is read. */
    @Volatile
    private var phone: Phone? = null
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()
    private var polling: Job? = null

    /** When each desktop's last poll began (uptime), and which are running; only used on the main thread. */
    private val pollBegan = HashMap<String, Long>()
    private val pollRuns = HashSet<String>()

    init {
        load()
    }

    private fun load(before: () -> Unit = {}) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    before()
                    Phone(
                        file,
                        storeFor = { bucket, creds -> S3Store(S3Location.of(bucket), SigV4Authorizer(creds), UrlConnectionTransport(), ::now) },
                        clock = ::now,
                        onChange = { s -> _ui.update { it.showing(s) } },
                    )
                }
            }
            result.fold(
                onSuccess = { p ->
                    phone = p
                    _ui.update { it.copy(loaded = true, unreadable = null, state = p.state, fingerprint = p.fingerprint) }
                    if (polling != null) pollDue()
                },
                // Only our own messages: others could quote the data.
                onFailure = { e -> _ui.update { it.copy(unreadable = if (e is FormatException) e.message else e.javaClass.simpleName) } },
            )
        }
    }

    /** Try to read the saved data once more. */
    fun readAgain() = load()

    /** Put the data that cannot be read aside and begin with a new identity. */
    fun startAfresh() = load(before = file::setAside)

    /**
     * Run [work] off the main thread, for the desktop [id] or (null) the phone
     * itself; [then] shows its result.
     */
    private fun <T> run(id: String?, work: Phone.() -> T, then: UiState.(Result<T>) -> UiState) {
        val phone = phone ?: return
        viewModelScope.launch {
            _ui.update { it.copy(running = it.running.plusElement(id)) }
            val result = withContext(Dispatchers.IO) { runCatching { phone.work() } }
            _ui.update { it.copy(running = it.running.minusElement(id)).then(result) }
        }
    }

    /** An operation that changes the desktop [id]; [done] is shown when it succeeds. */
    private fun op(id: String, done: String? = null, block: PhoneClient.(Desktop) -> Desktop) =
        run(id, { onDesktop(id) { block(it) to Unit } }) { result ->
            result.fold(
                onSuccess = { if (done != null) saying(id, done, error = false) else this },
                onFailure = { saying(id, message(it), error = true) },
            )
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

    // Desktops

    /** Show the desktop [id], and look for what is new from it. */
    fun openDesktop(id: String) {
        run(null, { update { it.opening(id) } }) { result ->
            result.exceptionOrNull()?.let { copy(status = message(it), error = true) } ?: this
        }
        poll(id)
    }

    /** What the user calls the desktop [id] on this phone; empty for no name. */
    fun rename(id: String, name: String) = op(id, "Saved.") { it.copy(name = cleanName(name)) }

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
        if (offer.phoneCredentials == null && _ui.value.state.savedCredentials(offer) == null) {
            _ui.update { it.copy(pendingOffer = offer, status = "The code carries no bucket keys: enter this phone's keys.", error = false) }
        } else {
            pair(offer, null)
        }
    }

    /** Pair with the desktop of [offer] and open it; the others stay. */
    fun pair(offer: PairingOffer, credentials: S3Credentials?) = run(null, { pair(offer, credentials) }) { result ->
        result.fold(
            onSuccess = {
                copy(
                    status = "Pairing requested. Compare the fingerprints, then trust this phone on the desktop.",
                    error = false, pendingOffer = null,
                )
            },
            // Without keys in the code it may be the saved or typed ones: ask for them.
            onFailure = { copy(status = message(it), error = true, pendingOffer = offer.takeIf { o -> o.phoneCredentials == null }) },
        )
    }

    fun unpair(id: String) {
        val label = _ui.value.state.desktop(id)?.label ?: return
        run(null, { unpair(id) }) { result ->
            result.fold(
                onSuccess = { copy(status = "Unpaired: $label.", error = false, stack = listOf(Route.Home)) },
                onFailure = { copy(status = message(it), error = true) },
            )
        }
    }

    // Settings

    /** The bucket settings of the desktop [id], or without one those for pairing. */
    fun saveSettings(id: String?, bucket: BucketSettings, accessKey: String, secretKey: String) {
        val creds = if (accessKey.isBlank() && secretKey.isBlank()) null else StoredCredentials(accessKey.trim(), secretKey.trim())
        val access = BucketAccess(bucket, creds)
        run(
            id,
            {
                S3Location.of(bucket) // check before saving
                if (id != null) onDesktop(id) { it.copy(access = access) to Unit } else update { it.copy(access = access) }
            },
        ) { result ->
            result.fold({ saying(id, "Saved.", error = false) }, { saying(id, message(it), error = true) })
        }
    }

    fun testConnection(id: String?) = run(id, { testConnection(id) }) { result ->
        result.fold({ saying(id, it, error = !it.startsWith("The bucket works")) }, { saying(id, message(it), error = true) })
    }

    // Messages

    /** Poll the desktop [id], unless that is going on already. */
    fun poll(id: String) {
        val phone = phone ?: return
        if (!pollRuns.add(id)) return
        pollBegan[id] = SystemClock.elapsedRealtime()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { phone.onDesktop(id) { d -> poll(d).let { it.desktop to it } } } }
            pollRuns -= id
            _ui.update { it.polled(id, result) }
        }
    }

    /** After a poll. What went wrong with a desktop that is not open is only shown where one is selected. */
    private fun UiState.polled(id: String, result: Result<PollResult>): UiState {
        if (state.desktop(id) == null) return this // unpaired meanwhile
        val r = result.getOrNull()
        val refused = r?.rejected?.takeIf { it.isNotEmpty() }?.let { "Refused ${it.size} object(s) that did not verify: ${it.first()}" }
        val problem = result.exceptionOrNull()?.let(::message) ?: refused
        val u = copy(checked = checked + (id to Checked(now(), problem)))
        if (id != desktop?.id) return u
        val status = when {
            problem != null -> problem
            r?.unsent != null -> notSentYet(r.unsent!!)
            r?.notice != null -> r.notice
            r != null && r.newItems > 0 -> "${r.newItems} new."
            error -> null // an earlier failure is over
            else -> status
        }
        return u.copy(status = status, error = problem != null || r?.unsent != null)
    }

    private fun pollDue() {
        val s = _ui.value.state
        val now = SystemClock.elapsedRealtime()
        for (d in s.desktops) {
            val began = pollBegan[d.id]
            if (began == null || now - began >= s.pollEvery(d) * 1000) poll(d.id)
        }
    }

    /** Poll while the app is in the foreground; see [PhoneState.pollEvery]. */
    fun startPolling() {
        if (polling?.isActive == true) return
        polling = viewModelScope.launch {
            while (isActive) {
                pollDue()
                delay(TICK)
            }
        }
    }

    fun stopPolling() {
        polling?.cancel()
        polling = null
    }

    fun markRead(id: String, key: String) = op(id) { markRead(it, key) }

    fun answer(id: String, questionId: String, status: QuestionStatus, choices: List<String>, text: String) =
        op(id, if (status == QuestionStatus.Declined) "Declined." else "Answer sent.") {
            send(it, Envelope.answer(questionId, status, choices, text))
        }

    fun reply(id: String, conversationId: String, body: String) = op(id, "Sent.") { send(it, Envelope.reply(conversationId, body)) }

    fun dismiss(id: String, conversationId: String) = op(id, "Dismissed.") { send(it, Envelope.dismiss(conversationId)) }

    fun sendText(id: String, body: String) = op(id, "Sent.") { send(it, Envelope.text(body)) }

    // Drafts

    private fun notSentYet(e: Exception) = "Not sent yet; it is kept here and tried again. ${message(e)}"

    /** Something the user did with a draft: kept until the desktop did it. Leaves the editor. */
    fun draftAction(id: String, envelope: Envelope, replaces: String? = null) =
        draftOp(id, leaveEditor = true) { draftAction(it, envelope, replaces) }

    fun sendDraftActionAgain(id: String, request: String) = draftOp(id) { sendDraftActionAgain(it, request) }

    fun forgetDraftAction(id: String, request: String) = op(id) { forgetDraftAction(it, request) }

    /** Back from the editor, past the screen of a draft that is another one now. */
    private fun afterEditing(u: UiState): List<Route> {
        if (u.route !is Route.EditDraft) return u.stack
        val drafts = u.desktop?.drafts()
        return u.stack.dropLast(1).dropLastWhile { it is Route.Draft && drafts?.find(it.key) == null }
    }

    private fun draftOp(id: String, leaveEditor: Boolean = false, block: PhoneClient.(Desktop) -> Pair<Desktop, Exception?>) =
        run(id, { onDesktop(id, block) }) { result ->
            result.fold(
                onSuccess = { unsent ->
                    // Until the desktop confirms it, the draft itself says that it waits.
                    val u = saying(id, unsent?.let(::notSentYet), error = unsent != null)
                    // Another desktop's editor may be open by now.
                    if (leaveEditor && id == desktop?.id) u.copy(stack = afterEditing(u)) else u
                },
                onFailure = { saying(id, message(it), error = true) },
            )
        }
}
