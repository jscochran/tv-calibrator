package tvcal.android

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import tvcal.android.storage.MenuLanguage
import tvcal.android.storage.TVRecord
import tvcal.kit.MsgParts
import tvcal.kit.mapMsgs
import java.util.Locale
import java.util.ServiceLoader

/**
 * Where texts come from when there are no Android resources: the unit tests, which run on a plain JVM,
 * name one in their resources that reads the English resource files. The app has none.
 */
interface TextSource {
    fun text(@StringRes id: Int, args: Array<out Any?>): String
    fun named(name: String, args: Array<out Any?>): String
    fun plural(@PluralsRes id: Int, quantity: Int, args: Array<out Any?>): String
    /** A text by name in English, for what leaves the phone (the same as [named] when the source is English). */
    fun englishNamed(name: String, args: Array<out Any?>): String = named(name, args)
    /** A text's name, and the id of a text by its name. */
    fun nameOf(@StringRes id: Int): String
    @StringRes fun idOf(name: String): Int
}

/**
 * Every text the person reads comes through here, so it is in the language the phone (or Android's
 * per-app language setting) has chosen. Most texts are made in plain functions, enums and the
 * engine, not only in composables, so the lookup does not need a composition. Texts are read from the
 * app's own resources, which follow the language also when no activity is open (a reminder from
 * RecheckWorker). A text read while composing is read again when the language changes: [refresh]
 * bumps a state that every [get] reads.
 */
object AppText {
    private var context: Context? = null
    private var pkg = ""
    private var epoch by mutableIntStateOf(0)

    /**
     * The unit tests' English texts. The plain unit tests have no Android resources; their resources name a
     * TextSource for this service (META-INF/services). An app has none, and is attached before it reads a text.
     */
    private val source: TextSource? by lazy {
        ServiceLoader.load(TextSource::class.java, TextSource::class.java.classLoader).firstOrNull()
    }

    /** [app] is the application: AppText keeps it and no activity, so nothing of a closed activity is held. */
    fun attach(app: Context) {
        context = app.applicationContext ?: app
        pkg = app.packageName
    }

    /** The language changed (MainActivity is made again): texts are read again. */
    fun refresh() {
        epoch++
    }

    private fun resources(): Resources? {
        @Suppress("UNUSED_VARIABLE") val language = epoch
        return context?.resources
    }

    private fun missing(): Nothing = error("AppText is not attached to the app yet")

    /** The English resources, and the ones a text is formatted with, for one list of languages. */
    private class Made(val locales: LocaleList, val english: Resources, val format: Resources)

    private var made: Made? = null

    /** Made once for each list of languages, and read under the same lock it is made under. */
    @Synchronized
    private fun made(r: Resources): Made {
        val locales = r.configuration.locales
        made?.let { if (it.locales == locales) return it }
        // Through a context of their own: Resources made over the app's AssetManager would set that shared
        // AssetManager to their language, and every text drawn after it would be in that language.
        fun inLanguage(l: Locale): Resources =
            (context ?: missing()).createConfigurationContext(Configuration(r.configuration).apply { setLocale(l) }).resources
        val english = inLanguage(Locale.ENGLISH)
        // A phone in a language the app has no texts for gets the English ones (values/); they are formatted, and
        // their plurals chosen, in English, as the code that wrote them did. Otherwise in the texts' own language
        // (the first of the phone's languages the app has, which need not be its first language).
        val texts = Locale.forLanguageTag(r.getString(R.string.texts_language))
        val format = when {
            texts.language == locales[0].language -> r
            texts.language == "en" -> english
            else -> inLanguage(texts)
        }
        return Made(locales, english, format).also { made = it }
    }

    private fun formatting(r: Resources): Resources = made(r).format

    private fun englishOf(r: Resources): Resources = made(r).english

    /** A text with no arguments (it may hold a plain percent sign: Resources.getString(id, ...) would format it). */
    fun get(@StringRes id: Int): String =
        resources()?.getString(id) ?: source?.text(id, emptyArray()) ?: missing()

    fun get(@StringRes id: Int, vararg args: Any?): String {
        val a = args.map(::argument).toTypedArray()
        return resources()?.let { formatting(it).getString(id, *a) } ?: source?.text(id, a) ?: missing()
    }

    fun plural(@PluralsRes id: Int, quantity: Int, vararg args: Any?): String {
        val a = args.map(::argument).toTypedArray()
        return resources()?.let { formatting(it).getQuantityString(id, quantity, *a) } ?: source?.plural(id, quantity, a) ?: missing()
    }

    /**
     * A sentence the engine made: a message (key and arguments, see Msg.kt in the kit), plain text that holds
     * messages ("Setup failed: " and one), or plain text alone (a state saved by an earlier version, a name).
     */
    fun text(s: String): String {
        val r = resources()
        return mapMsgs(s) { resolve(it, r, r?.let(::formatting), english = false) }
    }

    /**
     * The same sentence in English, whatever the language is: for what leaves the screen (the camera log, the
     * file the person shares, the lab tool's protocol), which stays English so that anyone can read it.
     */
    fun english(s: String): String {
        val en = resources()?.let(::englishOf)
        return mapMsgs(s) { resolve(it, en, en, english = true) }
    }

    private fun resolve(m: MsgParts, r: Resources?, format: Resources?, english: Boolean): String {
        val args = m.args.map { if (it is MsgParts) resolve(it, r, format, english) else it }.toTypedArray()
        if (r == null || format == null) {
            val s = source ?: missing()
            return if (english) s.englishNamed(m.key, args) else s.named(m.key, args)
        }
        val id = r.getIdentifier(m.key, "string", pkg)
        check(id != 0) { "no text named ${m.key}" }
        return if (args.isEmpty()) r.getString(id) else format.getString(id, *args)
    }

    private fun argument(a: Any?): Any? = if (a is String && a.indexOf('\u0001') >= 0) text(a) else a

    // MARK: what the TV shows

    /** Whether the texts are the English ones: the phone is in English, or in a language the app has no texts for. */
    fun inEnglish(): Boolean = Locale.forLanguageTag(get(R.string.texts_language)).language == "en"

    /**
     * How this TV's menus, controls and picture modes are named: as the user said its menus are (TVRecord.menuLanguage).
     * A TV without it (the demo, or one saved before it existed) gets them in the language with the English beside
     * them, which carries both. With the texts in English there is one form.
     */
    fun menuNames(answer: MenuLanguage?): MenuLanguage =
        if (inEnglish()) MenuLanguage.ENGLISH else answer ?: MenuLanguage.LOCAL

    fun menuNames(tv: TVRecord): MenuLanguage = menuNames(tv.menuLanguage)

    /**
     * A text that names something the TV shows, in [names]' form. [id] is its English form; the one in the
     * language is the text of the same name ending in "_in_language" (in English, the English one again).
     */
    fun name(names: MenuLanguage, @StringRes id: Int, vararg args: Any?): String =
        if (args.isEmpty()) get(twin(names, id)) else get(twin(names, id), *args)

    /**
     * The TV maker's word for one of the six colours in the form [names] asks for, or null for any other id. Red, Green and
     * Blue are the slider names; Cyan, Magenta and Yellow are given words (the maker's word, with the English beside it).
     */
    fun makerColour(names: MenuLanguage, id: String): TVName? = when (id.uppercase(Locale.ROOT)) {
        "RED" -> tvName(names, R.string.tvcode_control_red)
        "GREEN" -> tvName(names, R.string.tvcode_control_green)
        "BLUE" -> tvName(names, R.string.tvcode_control_blue)
        "CYAN" -> tvName(names, R.string.tvcode_colour_cyan)
        "MAGENTA" -> tvName(names, R.string.tvcode_colour_magenta)
        "YELLOW" -> tvName(names, R.string.tvcode_colour_yellow)
        else -> null
    }

    /** A name as [name] reads it, with its two halves for [joinNames]. */
    fun tvName(names: MenuLanguage, @StringRes id: Int): TVName {
        if (names == MenuLanguage.ENGLISH) {
            val english = get(id)
            return TVName(english, null, english, "", "")
        }
        return TVName.split(get(twin(names, id)), englishText(id))
    }

    /** The English text of [id], whatever the language is: the English half of a line that is put together. */
    private fun englishText(@StringRes id: Int): String {
        val r = resources()
        if (r == null) {
            val s = source ?: missing()
            return s.englishNamed(s.nameOf(id), emptyArray())
        }
        return englishOf(r).getString(id)
    }

    /** Names joined by [separator] ("Hue / Saturation / Luminance", "… › Colour Management System › Red"). */
    fun joinNames(names: MenuLanguage, separator: String, vararg parts: TVName): String =
        joined(names, parts.toList()) { it.joinToString(separator) }

    /** A name that holds another ("%1$s › 10 or 20 Point"), with it in its place. */
    fun joinNames(names: MenuLanguage, @StringRes holder: Int, part: TVName): String =
        joined(names, listOf(tvName(names, holder), part)) { (h, p) -> h.replace("%1\$s", p) }

    /**
     * In the language, the parts' halves in the language are joined first, and their English after them in one
     * pair of parentheses: "Imagem › Cor (Picture › Colour)". The English half is English: the words the given text
     * has in its own parentheses, or for a text that holds another ("%1$s › 10 ou 20 pontos (10 or 20 Point)") the
     * English text of the same name ("%1$s › 10 or 20 Point"), never the language's own "ou". A part whose English is inside its own sentence
     * ("o menu Balanço de branco (White Balance), muitas vezes em …") cannot be cut in two: then the parts are
     * joined as they are shown.
     */
    private fun joined(names: MenuLanguage, parts: List<TVName>, line: (List<String>) -> String): String {
        if (names == MenuLanguage.ENGLISH) return line(parts.map { it.english })
        if (parts.any { it.local == null }) return line(parts.map { it.shown })
        val local = line(parts.map { it.local!! })
        val english = line(parts.map { it.english })
        if (local == english) return local
        val brackets = parts.firstOrNull { it.open.isNotEmpty() } ?: return local
        return local + brackets.open + english + brackets.close
    }

    @StringRes
    private fun twin(names: MenuLanguage, @StringRes id: Int): Int {
        if (names == MenuLanguage.ENGLISH) return id
        val r = resources()
        if (r == null) {
            val s = source ?: missing()
            return s.idOf(s.nameOf(id) + "_in_language")
        }
        val local = r.getIdentifier(r.getResourceEntryName(id) + "_in_language", "string", pkg)
        check(local != 0) { "no text named ${r.getResourceEntryName(id)}_in_language" }
        return local
    }
}

/**
 * A name the TV shows, as one screen shows it ([shown]), and in two halves for joining with other names: [local],
 * its part in the language (null when its English is inside its sentence), and [english], its English form.
 * [open] and [close] are the parentheses the language puts the English in (" (" and ")", "（" and "）").
 */
class TVName internal constructor(
    val shown: String,
    val local: String?,
    val english: String,
    val open: String,
    val close: String,
) {
    companion object {
        /** A name that is the same in both forms (the maker's own word for a colour, "Red"). */
        fun plain(name: String): TVName = TVName(name, name, name, "", "")

        /**
         * "Imagem › Cor (Picture › Colour)": the text before its last parentheses, when nothing before has any, and the
         * words in them as the English half. [english] is the English text of the name, for what the parentheses cannot
         * give: a text without any, or one that holds another text ("%1$s ›") in the part in the language.
         */
        internal fun split(shown: String, english: String): TVName {
            val t = shown.trimEnd()
            val close = t.lastOrNull()?.toString()
            val open = when (close) {
                ")" -> "("
                "）" -> "（"
                else -> return TVName(shown, if ('(' in t || '（' in t) null else t, english, "", "")
            }
            // the parenthesis that opens the last pair, counted from the end (the English may hold a pair of its own)
            var depth = 0
            var at = -1
            for (i in t.indices.reversed()) {
                if (t[i].toString() == close) depth++
                if (t[i].toString() == open && --depth == 0) { at = i; break }
            }
            val before = if (at < 0) t else t.substring(0, at)
            if (at <= 0 || '(' in before || '（' in before || ')' in before || '）' in before) return TVName(shown, null, english, "", "")
            val local = before.trimEnd()
            val given = t.substring(at + 1, t.length - 1)
            return TVName(shown, local, if ("%1\$s" in local) english else given, before.substring(local.length) + open, close)
        }
    }
}
