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
}
