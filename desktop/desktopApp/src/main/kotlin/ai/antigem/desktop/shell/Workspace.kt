package ai.antigem.desktop.shell

import ai.antigem.data.devicelink.*
import ai.antigem.desktop.profile.*
import ai.antigem.desktop.session.DesktopCodexController
import ai.antigem.desktop.transport.*
import ai.antigem.domain.model.AgentKind
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal sealed interface AttachTarget {
    val profile: ProfileId
    val reference get() = ProfileRef(profile, (this as? Peer)?.fingerprint)

    data class Local(
        override val profile: ProfileId, val bridge: Int, val hub: Int, val create: Boolean = false,
        val mode: HubMode = HubMode.HTTP2, val expected: EndpointId? = null,
    ) : AttachTarget

    data class Peer(override val profile: ProfileId, val fingerprint: String, val root: Int, val expected: EndpointId? = null) : AttachTarget
}

internal enum class Issue {
    OFFLINE, UNAUTHORIZED, INCOMPATIBLE, INVALID, CHANGED, LOCKED, CREDENTIAL, VAULT, MISSING,
    BUSY, STORAGE, PROFILE_VERSION, DAMAGED, DENIED, RESPONSE, ACCOUNT,
}
internal enum class Authentication { UNKNOWN, CHECKING, SIGNED_IN, SIGNED_OUT, REJECTED, FAILED, PRIVATE }

internal data class WorkspaceState(
    val target: AttachTarget? = null,
    val loading: Boolean = false,
    val issue: Issue? = null,
    val attached: Boolean = false,
    val peer: PeerConnection? = null,
    val hub: HubState? = null,
    val auth: Authentication = Authentication.UNKNOWN,
    val agents: Map<AgentKind, Availability> = emptyMap(),
    val checking: AgentKind? = null,
    val listing: Boolean = false,
    val projects: List<String>? = null,
    val readIssue: Issue? = null,
)

internal fun Access.Problem.issue() = when (this) {
    Access.Problem.MISSING -> Issue.MISSING
    Access.Problem.BUSY -> Issue.BUSY
    Access.Problem.STALE -> Issue.CHANGED
    Access.Problem.CORRUPT -> Issue.DAMAGED
    Access.Problem.INCOMPATIBLE -> Issue.PROFILE_VERSION
    Access.Problem.STORAGE_ERROR -> Issue.STORAGE
    Access.Problem.LOCKED -> Issue.LOCKED
    Access.Problem.UNAVAILABLE -> Issue.VAULT
    Access.Problem.CREDENTIAL_MISSING -> Issue.CREDENTIAL
}

private class Blocked(val issue: Issue) : IOException()
private fun <T> Access<T>.valueOrFail(): T = when (this) {
    is Access.Ready -> value
    is Access.Problem -> throw Blocked(issue())
}

private fun Exception.issue() = when (this) {
    is Blocked -> issue
    is TransportFailure -> when (fault) {
        Fault.OFFLINE -> Issue.OFFLINE
        Fault.UNAUTHORIZED -> Issue.UNAUTHORIZED
        Fault.INCOMPATIBLE -> Issue.INCOMPATIBLE
        Fault.ACCOUNT_CHANGED -> Issue.ACCOUNT
        else -> Issue.RESPONSE
    }
    is PairFailure -> when (reason) {
        "unsupported_version", "unsupported_capability" -> Issue.INCOMPATIBLE
        "permission_denied" -> Issue.DENIED
        "session_busy" -> Issue.BUSY
        "identity_changed" -> Issue.CHANGED
        else -> Issue.OFFLINE
    }
    is LinkFailure -> when (fault) {
        LinkFault.AUTHENTICATION, LinkFault.DENIED -> Issue.UNAUTHORIZED
        LinkFault.WRONG_OWNER, LinkFault.STALE -> Issue.CHANGED
        LinkFault.UNSUPPORTED, LinkFault.INCOMPATIBLE -> Issue.INCOMPATIBLE
        else -> Issue.OFFLINE
    }
    is TimeoutCancellationException, is IOException -> Issue.OFFLINE
    is IllegalArgumentException -> Issue.INVALID
    else -> Issue.RESPONSE
}

// This is the signed-out, projectless inspection scope. An auth bit is never
// a provider identity and cannot reopen a writer, queue or chat session.
private fun ProfileOwner.inspectionOwner() =
    SessionOwner(this, Workspace.Projectless, Account.SignedOut, AgentKind.AGY, AgentId("agy"))

/** Window commands and state publication are serialized on the window dispatcher.
 * Only one attempt can publish, even if an OS credential prompt returns late. */
internal class WorkspaceController(
    private val scope: CoroutineScope,
    private val roots: DesktopRoots,
    private val profiles: DesktopProfiles,
    val version: String,
) : AutoCloseable {
    private val mutable = MutableStateFlow(WorkspaceState())
    val state = mutable.asStateFlow()
    val codex = DesktopCodexController(scope, roots, profiles.preferences)
    private var attempt: Job? = null
    private var slot: DesktopTransport? = null
    private var read: Job? = null
    private var closed = false

    fun openCodex(workspace: Project? = null) {
        val transport = slot ?: return
        val attached = transport.state.value as? Connection.Attached ?: return
        val bridge = attached.service as? BridgeGeneration ?: return
        codex.open(bridge, transport.state, workspace)
    }

    fun disconnect() {
        codex.closeCodex()
        attempt?.cancel()
        attempt = null
        read?.cancel()
        read = null
        slot?.close()
        slot = null
        mutable.value = WorkspaceState()
    }

    override fun close() {
        closed = true
        codex.close()
        disconnect()
    }

    fun attach(target: AttachTarget, token: ByteArray? = null) {
        if (closed) {
            token?.fill(0)
            return
        }
        disconnect()
        mutable.value = WorkspaceState(target, loading = true)
        val transport = DesktopTransport(profiles)
        slot = transport
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                when (target) {
                    is AttachTarget.Local -> observe(transport, local(target, token))
                    is AttachTarget.Peer -> {
                        require(target.root in 1..16 && target.fingerprint.matches(Regex("[0-9a-f]{64}")))
                        val ui = coroutineContext.minusKey(Job)
                        withBorrowedPeer(roots, profiles, target.profile, version) { services ->
                            withContext(ui) {
                                val channel = services.channel
                                if (channel.peer != target.fingerprint) throw Blocked(Issue.CHANGED)
                                val file = profiles.preferences.profile(target.reference)
                                val saved = file.read()
                                val existing = if (saved == Access.Problem.MISSING) null else saved.valueOrFail().preferences
                                if (target.expected != null && existing?.endpoint != target.expected) throw Blocked(Issue.CHANGED)
                                val host = ProfileOwner(target.profile, InstallationId(channel.peer), readerEnvironment)
                                val route = LinkedRoute(host.inspectionOwner(), existing?.endpoint ?: EndpointId.new(), services, target.root)
                                if (existing == null) {
                                    // Do not reserve a durable binding on version mismatch or denied consent.
                                    services.metadata()
                                    file.save(null, ProfilePreferences(host, route.endpoint, endpointFingerprint = route.fingerprint)).valueOrFail()
                                }
                                observe(transport, route, verified = existing == null)
                            }
                        }.valueOrFail()
                    }
                }
            } catch (e: Exception) {
                ensureActive()
                mutable.value = WorkspaceState(mutable.value.target, issue = e.issue())
            } finally {
                transport.close()
            }
        }
        job.invokeOnCompletion { token?.fill(0) }
        attempt = job
        job.start()
    }

    private suspend fun local(target: AttachTarget.Local, token: ByteArray?): Route {
        require(target.bridge in 1..65535 && target.hub in 1..65535 && target.hub != target.bridge)
        if (token != null && !DesktopTransport.validToken(token)) throw Blocked(Issue.UNAUTHORIZED)
        val file = profiles.preferences.profile(target.reference)
        val profile = if (target.create) {
            if (token == null) throw Blocked(Issue.CREDENTIAL)
            // A fresh user-confirmed installation binding, never derived from a port or secret.
            ProfilePreferences(ProfileOwner(target.profile, InstallationId(UUID.randomUUID().toString()),
                EnvironmentId("desktop-loopback")), EndpointId.new())
        } else file.read().valueOrFail().preferences
        if (profile.owner.environment.value != "desktop-loopback" ||
            target.expected != null && profile.endpoint != target.expected) throw Blocked(Issue.CHANGED)
        val route = Route(profile.owner.inspectionOwner(), profile.endpoint, "http://127.0.0.1:${target.bridge}",
            "http://127.0.0.1:${target.hub}", version, target.mode)
        if (target.create) {
            file.save(null, profile.copy(endpointFingerprint = route.fingerprint)).valueOrFail()
            mutable.value = WorkspaceState(target.copy(create = false, expected = route.endpoint), loading = true)
        } else if (profile.endpointFingerprint != route.fingerprint) throw Blocked(Issue.CHANGED)
        if (token != null) {
            try { profiles.saveBridgeToken(route.owner, route.endpoint, token).valueOrFail() }
            finally { token.fill(0) }
        }
        return route
    }

    private suspend fun observe(transport: DesktopTransport, route: TransportRoute, verified: Boolean = false) {
        currentCoroutineContext().ensureActive()
        transport.select(route)
        transport.state.collectLatest { connection ->
            read?.cancel()
            read = null
            val target = mutable.value.target
            when (connection) {
                is Connection.Failed -> throw TransportFailure(connection.fault)
                is Connection.Blocked -> throw Blocked(connection.problem.issue())
                Connection.Connecting -> mutable.value = WorkspaceState(target, loading = true)
                Connection.Disconnected, Connection.Paused -> throw Blocked(Issue.OFFLINE)
                is Connection.Attached -> {
                    val service = connection.service
                    if (route is LinkedRoute) {
                        // A channel snapshot alone proves neither compatibility nor permission.
                        if (!verified) (service as LinkedGeneration).metadata()
                        currentCoroutineContext().ensureActive()
                        mutable.value = WorkspaceState(target, attached = true, peer = route.services.channel,
                            auth = Authentication.PRIVATE)
                    } else {
                        (service as BridgeGeneration).hubObservation.collectLatest { observation ->
                            val ready = observation.state == HubState.READY
                            val auth = when {
                                observation.authRejected -> Authentication.REJECTED
                                ready -> Authentication.CHECKING
                                else -> Authentication.UNKNOWN
                            }
                            mutable.value = mutable.value.copy(loading = false, attached = true,
                                hub = observation.state, auth = auth)
                            if (ready) {
                                val result = try {
                                    if (service.signedIn()) Authentication.SIGNED_IN else Authentication.SIGNED_OUT
                                } catch (e: Exception) {
                                    currentCoroutineContext().ensureActive()
                                    if ((e as? TransportFailure)?.fault == Fault.HUB_AUTH) Authentication.REJECTED
                                    else Authentication.FAILED
                                }
                                mutable.value = mutable.value.copy(auth = result)
                            }
                        }
                    }
                }
            }
        }
    }

    /** Reads are explicit. They may consume a one-time grant or run a local CLI status check. */
    fun check(kind: AgentKind? = null) {
        val transport = slot ?: return
        val attached = transport.state.value as? Connection.Attached ?: return
        val service = attached.service
        val before = mutable.value
        if (!before.attached || before.checking != null || before.listing) return
        mutable.value = before.copy(checking = kind, listing = kind == null, readIssue = null,
            projects = if (kind == null) null else before.projects, agents = before.agents - listOfNotNull(kind))
        read = scope.launch {
            fun publish(update: WorkspaceState.() -> WorkspaceState) {
                if (isActive && transport.state.value === attached && slot === transport)
                    mutable.value = mutable.value.update()
            }
            try {
                if (kind == null) {
                    val names = service.projects().take(64).map { row ->
                        row.name.take(128).filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
                    }
                    publish { copy(projects = names) }
                } else {
                    val availability = when (service) {
                        is BridgeGeneration -> service.availability(kind)
                        is LinkedGeneration -> if (service.running(kind.linked())) Availability.RUNNING else Availability.STOPPED
                        else -> throw Blocked(Issue.DENIED)
                    }
                    publish { copy(agents = agents + (kind to availability)) }
                }
            } catch (e: Exception) {
                ensureActive()
                publish { copy(readIssue = e.issue()) }
            } finally {
                publish { copy(checking = null, listing = false) }
            }
        }
    }
}

private fun AgentKind.linked() = when (this) {
    AgentKind.AGY -> LinkedAgent.ANTIGRAVITY
    AgentKind.CLAUDE -> LinkedAgent.CLAUDE
    AgentKind.CODEX -> LinkedAgent.CODEX
    AgentKind.OPENCODE -> LinkedAgent.OPENCODE
    AgentKind.DSH -> LinkedAgent.DEEPSEEK
    AgentKind.ALPHACODE, AgentKind.LOCAL -> throw Blocked(Issue.DENIED)
}
