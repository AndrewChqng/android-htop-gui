package com.andrewchqng.htop.ui

import android.graphics.Paint
import android.graphics.Typeface
import java.io.File
import kotlin.math.abs

data class TerminalFontOption(
    val id: String,
    val displayName: String,
    val isMonospace: Boolean,
)

object TerminalFont {

    const val DEFAULT_FONT_ID = ""
    private const val PREFIX_FAMILY = "family:"
    private const val PREFIX_FILE = "file:"
    private const val MONOSPACE_TOLERANCE_PX = 0.05f

    private val FONT_DIRS = listOf(
        "/system/fonts",
        "/product/fonts",
        "/system_ext/fonts",
    )

    private val BUILT_IN_FAMILIES = listOf(
        "sans-serif" to "Sans-serif",
        "serif" to "Serif",
    )

    private val MONO_PROBE_GLYPHS = arrayOf("i", "0", "W", " ", "|")

    @Volatile
    private var cachedOptions: Pair<String, List<TerminalFontOption>>? = null

    private val SKIP_STYLE_REGEX = Regex(
        """[-_](Bold|Italic|BoldItalic|Medium|Light|Thin|XThin|Black|SemiBold|ExtraBold|ExtraLight|Condensed|VF|UI)(?:[-_.]|$)""",
        RegexOption.IGNORE_CASE,
    )

    private val SKIP_SCRIPT_REGEX = Regex(
        """^(AndroidClock|CarroisGothic|ComingSoon|DancingScript|DroidNaskh|DroidSans(Armenian|Devanagari|Ethiopic|Fallback|Georgian|Hebrew|Tamil|Thai)|FZZW|Myanmar|NotoColor|NotoNaskh|NotoSans[A-Z]|NotoSerif[A-Z]|OSans-Solid-Digits|.*Emoji.*|.*Clock.*|.*Symbol.*|.*Math.*|.*CJK.*|.*Hans.*|.*Hant.*)""",
        RegexOption.IGNORE_CASE,
    )

    private val REGULAR_SUFFIX_REGEX = Regex("""[-_]Regular$""", RegexOption.IGNORE_CASE)
    private val CAMEL_SPLIT_REGEX = Regex("""(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])""")

    fun isMonospaceWidths(
        baseWidth: Float,
        widths: FloatArray,
        tolerancePx: Float = MONOSPACE_TOLERANCE_PX,
    ): Boolean {
        if (baseWidth <= 0f) {
            return false
        }
        return widths.all { abs(it - baseWidth) <= tolerancePx }
    }

    private fun measureMonospaceProbes(
        paint: Paint,
        normal: Typeface,
        bold: Typeface,
        italic: Typeface,
        boldItalic: Typeface,
    ): FloatArray {
        paint.typeface = normal
        val baseWidth = paint.measureText("M")
        val probes = FloatArray(MONO_PROBE_GLYPHS.size * 2 + 3)
        var i = 0
        for (glyph in MONO_PROBE_GLYPHS) {
            probes[i++] = paint.measureText(glyph)
        }
        paint.typeface = bold
        probes[i++] = paint.measureText("M")
        for (glyph in MONO_PROBE_GLYPHS) {
            probes[i++] = paint.measureText(glyph)
        }
        paint.typeface = italic
        probes[i++] = paint.measureText("M")
        paint.typeface = boldItalic
        probes[i] = paint.measureText("M")
        paint.typeface = normal
        return floatArrayOf(baseWidth, *probes)
    }

    fun checkMonospace(
        paint: Paint,
        normal: Typeface,
        bold: Typeface,
        italic: Typeface,
        boldItalic: Typeface,
    ): Boolean {
        val measured = measureMonospaceProbes(paint, normal, bold, italic, boldItalic)
        val baseWidth = measured[0]
        val probes = measured.copyOfRange(1, measured.size)
        return isMonospaceWidths(baseWidth, probes)
    }

    fun shouldIncludeFontFile(fileName: String): Boolean {
        val lower = fileName.lowercase()
        if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) {
            return false
        }
        if (SKIP_STYLE_REGEX.containsMatchIn(fileName)) {
            return false
        }
        val stem = fileName.substringBeforeLast('.')
        return !SKIP_SCRIPT_REGEX.containsMatchIn(stem)
    }

    fun formatDisplayName(fileName: String): String {
        val stem = fileName.substringBeforeLast('.')
            .replace(REGULAR_SUFFIX_REGEX, "")
            .replace('-', ' ')
            .replace('_', ' ')
        return stem
            .replace(CAMEL_SPLIT_REGEX, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifEmpty { stem }
    }

    fun isAllowedFontPath(path: String): Boolean =
        FONT_DIRS.any { dir -> path.startsWith("$dir/") }

    fun resolveTypeface(fontId: String): Typeface {
        if (fontId.isEmpty() || fontId == DEFAULT_FONT_ID) {
            return Typeface.MONOSPACE
        }
        if (fontId.startsWith(PREFIX_FAMILY)) {
            val family = fontId.removePrefix(PREFIX_FAMILY)
            return if (BUILT_IN_FAMILIES.any { it.first == family }) {
                Typeface.create(family, Typeface.NORMAL)
            } else {
                Typeface.MONOSPACE
            }
        }
        if (fontId.startsWith(PREFIX_FILE)) {
            val rawPath = fontId.removePrefix(PREFIX_FILE)
            val file = File(rawPath)
            val canonical = runCatching { file.canonicalPath }.getOrNull() ?: return Typeface.MONOSPACE
            if (isAllowedFontPath(canonical) && file.isFile && file.canRead()) {
                return runCatching { Typeface.createFromFile(file) }.getOrDefault(Typeface.MONOSPACE)
            }
        }
        return Typeface.MONOSPACE
    }

    fun loadOptionsAsync(defaultLabel: String, onLoaded: (List<TerminalFontOption>) -> Unit) {
        cachedOptions?.let { (cachedLabel, list) ->
            if (cachedLabel == defaultLabel) {
                onLoaded(list)
                return
            }
        }
        Thread({
            val options = loadOptions(defaultLabel)
            onLoaded(options)
        }, "htop-font-scan").apply {
            isDaemon = true
            start()
        }
    }

    fun loadOptions(defaultLabel: String): List<TerminalFontOption> {
        cachedOptions?.let { (cachedLabel, list) ->
            if (cachedLabel == defaultLabel) {
                return list
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 24f }
        val defaultMono = isMonoFast(paint, Typeface.MONOSPACE)
        val seenNames = mutableSetOf<String>()
        val monoOptions = mutableListOf<TerminalFontOption>()
        val otherOptions = mutableListOf<TerminalFontOption>()

        for (dirPath in FONT_DIRS) {
            val dir = File(dirPath)
            if (!dir.isDirectory || !dir.canRead()) {
                continue
            }
            val files = dir.listFiles() ?: continue
            for (file in files) {
                if (!file.isFile || !file.canRead()) {
                    continue
                }
                val name = file.name
                if (!shouldIncludeFontFile(name)) {
                    continue
                }
                val display = formatDisplayName(name)
                val key = display.lowercase()
                if (!seenNames.add(key)) {
                    continue
                }
                val tf = runCatching { Typeface.createFromFile(file) }.getOrNull() ?: continue
                val isMono = isMonoFast(paint, tf)
                val option = TerminalFontOption(
                    id = "$PREFIX_FILE${file.absolutePath}",
                    displayName = display,
                    isMonospace = isMono,
                )
                if (isMono) {
                    monoOptions += option
                } else {
                    otherOptions += option
                }
            }
        }

        monoOptions.sortBy { it.displayName.lowercase() }
        otherOptions.sortBy { it.displayName.lowercase() }

        val familyOptions = BUILT_IN_FAMILIES.mapNotNull { (family, label) ->
            if (!seenNames.add(label.lowercase())) {
                return@mapNotNull null
            }
            val tf = Typeface.create(family, Typeface.NORMAL)
            TerminalFontOption(
                id = "$PREFIX_FAMILY$family",
                displayName = label,
                isMonospace = isMonoFast(paint, tf),
            )
        }

        val result = ArrayList<TerminalFontOption>(1 + monoOptions.size + otherOptions.size + familyOptions.size).apply {
            add(TerminalFontOption(DEFAULT_FONT_ID, defaultLabel, defaultMono))
            addAll(monoOptions)
            addAll(otherOptions)
            addAll(familyOptions)
        }
        cachedOptions = defaultLabel to result
        return result
    }

    private fun isMonoFast(paint: Paint, base: Typeface): Boolean =
        checkMonospace(
            paint = paint,
            normal = base,
            bold = Typeface.create(base, Typeface.BOLD),
            italic = Typeface.create(base, Typeface.ITALIC),
            boldItalic = Typeface.create(base, Typeface.BOLD_ITALIC),
        )
}
