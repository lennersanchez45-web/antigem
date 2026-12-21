package ai.antigem.ui.onboarding

import ai.antigem.domain.model.AgentKind
import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The first-launch setup ([OnboardingHost]): whether it is done, the step it was left on, and what was picked in it (so
 * a setup closed halfway opens again where it was). Its own small preferences file, read once at start.
 *
 * People who used the app before this setup existed count as set up when they had already picked their agents (the old
 * first-launch step). That is looked at once, the first time this version starts, so a new user who closes the app in
 * the middle of the new setup (after its agents step) is not taken for one of them.
 */
object FirstSetup {
    private const val PREFS = "first_setup"
    private const val KEY_DONE = "done"
    private const val KEY_STEP = "step"
    private const val KEY_LINUX = "linux"
    private const val KEY_AGENTS = "agents"
    private const val KEY_GEMMY = "gemmy"
    private const val KEY_TERMINAL_ICON = "terminal_icon"
    private const val KEY_TERMINAL_STYLE = "terminal_style"
    private const val KEY_MENU_TIP = "menu_tip"

    /** How the agents get a place to run: picked on the Linux step. */
    enum class Linux { INSTALLED, CHROOT, SERVER, PC, SKIPPED }

    private var prefs: SharedPreferences? = null

    private val _done = MutableStateFlow(true)
    /** The setup is finished (or was never needed); false while a new user is in it. */
    val done: StateFlow<Boolean> = _done.asStateFlow()

    private val _menuTip = MutableStateFlow(false)
    /** The one-time tip on the chat's menu button, right after the setup. */
    val menuTip: StateFlow<Boolean> = _menuTip.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.contains(KEY_DONE)) {
            p.edit().putBoolean(KEY_DONE, ai.antigem.data.agent.AgentPreferences.hasChosenSync(context)).commit()
        }
        prefs = p
        _done.value = p.getBoolean(KEY_DONE, false)
        _menuTip.value = p.getBoolean(KEY_MENU_TIP, false)
    }

    /** The step to open on (the one the setup was left on), or null for the first. */
    fun savedStep(): String? = prefs?.getString(KEY_STEP, null)

    fun saveStep(step: String) {
        prefs?.edit()?.putString(KEY_STEP, step)?.apply()
    }

    /** What the Linux step ended with, also after the setup (a skipped install is not asked again at every start). */
    val linux: Linux?
        get() = prefs?.getString(KEY_LINUX, null)?.let { v -> Linux.entries.firstOrNull { it.name == v } }

    fun setLinux(value: Linux?) {
        prefs?.edit()?.apply { if (value == null) remove(KEY_LINUX) else putString(KEY_LINUX, value.name) }?.apply()
    }

    /** The agents ticked on the agents step (applied when the setup finishes); empty until then. */
    val agents: Set<AgentKind>
        get() = prefs?.getStringSet(KEY_AGENTS, null).orEmpty()
            .mapNotNull { n -> AgentKind.entries.firstOrNull { it.name == n } }.toSet()

    fun setAgents(value: Set<AgentKind>) {
        prefs?.edit()?.putStringSet(KEY_AGENTS, value.map { it.name }.toSet())?.apply()
    }

    val gemmy: Boolean get() = prefs?.getBoolean(KEY_GEMMY, true) ?: true

    fun setGemmy(on: Boolean) {
        prefs?.edit()?.putBoolean(KEY_GEMMY, on)?.apply()
    }

    val terminalIcon: Boolean get() = prefs?.getBoolean(KEY_TERMINAL_ICON, false) ?: false

    val terminalStyle: String
        get() = prefs?.getString(KEY_TERMINAL_STYLE, null) ?: ai.antigem.data.preferences.TerminalLauncherManager.STYLE_ANTITERM

    fun setTerminalIcon(on: Boolean, style: String) {
        prefs?.edit()?.putBoolean(KEY_TERMINAL_ICON, on)?.putString(KEY_TERMINAL_STYLE, style)?.apply()
    }

    /** The last step was confirmed: the app opens (and its menu shows its tip once). */
    fun finish() {
        prefs?.edit()?.putBoolean(KEY_DONE, true)?.putBoolean(KEY_MENU_TIP, true)?.remove(KEY_STEP)?.commit()
        _menuTip.value = true
        _done.value = true
    }

    /**
     * Developer options → Replay first-run setup: the setup opens again on its first page. Its answers start as the app
     * is now ([agents], [gemmy], the Terminal icon), so going through it without changing anything keeps everything.
     */
    fun replay(agents: Set<AgentKind>, gemmy: Boolean, terminalIcon: Boolean, terminalStyle: String) {
        val p = prefs ?: return
        p.edit()
            .putStringSet(KEY_AGENTS, agents.map { it.name }.toSet())
            .putBoolean(KEY_GEMMY, gemmy)
            .putBoolean(KEY_TERMINAL_ICON, terminalIcon)
            .putString(KEY_TERMINAL_STYLE, terminalStyle)
            .remove(KEY_STEP)
            .putBoolean(KEY_DONE, false)
            .commit()
        _done.value = false
    }

    /** Developer options → Show one-time notices again: the menu button's tip shows again (once the app is quiet). */
    fun showMenuTipAgain() {
        prefs?.edit()?.putBoolean(KEY_MENU_TIP, true)?.apply()
        _menuTip.value = true
    }

    fun dismissMenuTip() {
        if (!_menuTip.value) return
        _menuTip.value = false
        prefs?.edit()?.putBoolean(KEY_MENU_TIP, false)?.apply()
    }
}

/**
 * Whether the app is "quiet": the setup is done and no start-up notice (MainActivity's queue: updates, the security
 * review, what's new…) is open or waiting. Things that would otherwise pop up on their own (the agy update question, the
 * menu tip) wait for it, so they never land on top of another dialog.
 */
object StartupGate {
    private val _quiet = MutableStateFlow(false)
    val quiet: StateFlow<Boolean> = _quiet.asStateFlow()

    fun set(quiet: Boolean) {
        if (_quiet.value != quiet) _quiet.value = quiet
    }
}
