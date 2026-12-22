package ai.antigem.desktop.theme

import ai.antigem.desktop.profile.DesktopAppearancePrefs
import ai.antigem.domain.model.AgentKind
import ai.antigem.theme.FontOption
import ai.antigem.theme.ThemeFonts
import ai.antigem.theme.hasValidFontHeader
import ai.antigem.theme.hasValidFontSize
import ai.antigem.ui.components.AgentLogoPainter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import org.jetbrains.skia.Data as SkiaData
import org.jetbrains.skia.FontMgr as SkiaFontMgr
import org.jetbrains.skia.Image as SkiaImage

/**
 * Desktop font loader and brand asset provider.
 *
 * - Loads bundled JetBrains Mono NL (`fonts/jetbrains_mono_regular.ttf` + `jetbrains_mono_bold.ttf`)
 *   from classpath bytes so packaged JARs and read-only install directories always work.
 * - Uses Skia/OS fallback automatically for emoji, CJK, Arabic/Hebrew RTL, and missing glyphs.
 * - Validates custom font files via shared SFNT magic-header + size checks before decoding with Skia,
 *   always falling back to [FontFamily.Default] if a file is unreadable, invalid, or missing.
 */
internal object DesktopFonts {
    private const val JB_REGULAR = "/fonts/jetbrains_mono_regular.ttf"
    private const val JB_BOLD = "/fonts/jetbrains_mono_bold.ttf"

    private val customCache = ConcurrentHashMap<String, FontFamily>()
    private var appFamilyState by mutableStateOf<FontFamily>(FontFamily.Default)
    private var chatFamilyState by mutableStateOf<FontFamily>(FontFamily.Default)
    private var bound = false

    val jetBrainsMono: FontFamily by lazy { loadJetBrainsMono() }

    fun ensureBound() {
        if (bound) return
        bound = true
        ThemeFonts.bind(
            app = { appFamilyState },
            chat = { chatFamilyState },
            mono = jetBrainsMono,
        )
    }

    fun apply(prefs: DesktopAppearancePrefs) {
        ensureBound()
        appFamilyState = resolveFamily(prefs.resolvedAppFont(), prefs.customAppFontPath)
        chatFamilyState = resolveFamily(prefs.resolvedChatFont(), prefs.customChatFontPath)
    }

    fun resolveFamily(option: FontOption, customPath: String?): FontFamily = when (option) {
        FontOption.DEFAULT -> FontFamily.Default
        FontOption.SERIF -> FontFamily.Serif
        FontOption.MONO -> FontFamily.Monospace
        FontOption.JETBRAINS -> jetBrainsMono
        FontOption.FILE -> customPath?.let(::loadCustomFont) ?: FontFamily.Default
    }

    /** Validates and decodes a user-selected `.ttf`/`.otf`/`.ttc` file without crashing on malformed bytes. */
    fun loadCustomFont(path: String): FontFamily? {
        val file = File(path)
        if (!file.isFile || !file.canRead()) return null
        val len = file.length()
        if (!hasValidFontSize(len) || !hasValidFontHeader(file)) return null
        val key = "${file.absolutePath}:${file.lastModified()}:$len"
        customCache[key]?.let { return it }
        return runCatching {
            val bytes = file.readBytes()
            if (!hasValidFontSize(bytes.size.toLong()) || !hasValidFontHeader(bytes)) return null
            // Validate decode via Skia first so malformed tables never poison Compose text layout.
            val skiaFace = SkiaFontMgr.default.makeFromData(SkiaData.makeFromBytes(bytes))
                ?: return null
            skiaFace.close()
            val family = FontFamily(
                Font(identity = "custom:$key", data = bytes, weight = FontWeight.Normal, style = FontStyle.Normal)
            )
            if (customCache.size >= 16) customCache.clear()
            customCache[key] = family
            family
        }.getOrNull()
    }

    internal fun loadBundledResourceBytes(resourcePath: String): ByteArray? =
        DesktopFonts::class.java.getResourceAsStream(resourcePath)?.use { it.readBytes() }

    private fun loadJetBrainsMono(): FontFamily {
        val regular = loadBundledResourceBytes(JB_REGULAR)?.takeIf { hasValidFontHeader(it) }
        val bold = loadBundledResourceBytes(JB_BOLD)?.takeIf { hasValidFontHeader(it) }
        if (regular == null) return FontFamily.Monospace
        return runCatching {
            val fonts = buildList {
                add(Font(identity = "jetbrains-mono-nl-regular", data = regular, weight = FontWeight.Normal, style = FontStyle.Normal))
                if (bold != null) {
                    add(Font(identity = "jetbrains-mono-nl-bold", data = bold, weight = FontWeight.Bold, style = FontStyle.Normal))
                }
            }
            FontFamily(fonts)
        }.getOrElse { FontFamily.Monospace }
    }
}

/** Desktop raster logo loader backed by single-source PNGs packaged under `/logos/`. */
internal object DesktopAgentLogoPainter : AgentLogoPainter {
    private val bitmapCache = ConcurrentHashMap<String, ImageBitmap>()

    private fun resourceFor(agent: AgentKind, onDark: Boolean): String? = when (agent) {
        AgentKind.AGY -> "/logos/agent_logo_antigravity.png"
        AgentKind.CLAUDE -> "/logos/agent_logo_claude_code.png"
        AgentKind.OPENCODE -> if (onDark) "/logos/agent_logo_opencode_on_dark.png" else "/logos/agent_logo_opencode_on_light.png"
        AgentKind.CODEX -> "/logos/agent_logo_codex.png"
        AgentKind.DSH -> "/logos/agent_logo_deepseek_harness.png"
        AgentKind.ALPHACODE, AgentKind.LOCAL -> null
    }

    internal fun loadBitmap(agent: AgentKind, onDark: Boolean): ImageBitmap? {
        val path = resourceFor(agent, onDark) ?: return null
        bitmapCache[path]?.let { return it }
        val bytes = DesktopFonts.loadBundledResourceBytes(path) ?: return null
        return runCatching {
            SkiaImage.makeFromEncoded(bytes).use { image ->
                image.toComposeImageBitmap().also { bitmapCache[path] = it }
            }
        }.getOrNull()
    }

    @androidx.compose.runtime.Composable
    override fun painterFor(agent: AgentKind, onDark: Boolean) =
        remember(agent, onDark) { loadBitmap(agent, onDark)?.let(::BitmapPainter) }
}
