/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kiteplot.format

/** A word or letter for a large number: a thousand is 10 to the [power] 3, and its [suffix] is `K` in English and ` mil` in Spanish. */
public class ShortForm(public val power: Int, public val suffix: String) {
    init {
        require(power > 0) { "the power of a short form must be 1 or more, got $power" }
    }

    override fun equals(other: Any?): Boolean = other is ShortForm && other.power == power && other.suffix == suffix
    override fun hashCode(): Int = power * 31 + suffix.hashCode()
    override fun toString(): String = "ShortForm($power, '$suffix')"

    public companion object {
        /** `K`, `M`, `B` and `T`. */
        public val English: List<ShortForm> = listOf(ShortForm(3, "K"), ShortForm(6, "M"), ShortForm(9, "B"), ShortForm(12, "T"))

        /**
         * The short forms of the language [tag], such as "de" or "pt-BR", the same on every platform. The list is empty for a language
         * that KitePlot does not know, and its numbers are then written in full.
         */
        public fun of(tag: String): List<ShortForm> {
            val parts = tag.replace('_', '-').substringBefore("-u-").split('-')
            // Java and Android can still give the old codes of Hebrew, Indonesian and Filipino.
            val language = parts[0].lowercase().let { mapOf("iw" to "he", "in" to "id", "tl" to "fil")[it] ?: it }
            val region = parts.drop(1).firstOrNull { it.length == 2 }?.uppercase()
            val script = parts.drop(1).firstOrNull { it.length == 4 }?.lowercase()?.replaceFirstChar { it.uppercase() }
            val nearest = when {
                language == "es" && region != null && region != "ES" -> "es-419"
                language == "pt" && region != null && region != "BR" -> "pt-PT"
                else -> language
            }
            val found = FORMS["$language-$region"] ?: FORMS["$language-$script"] ?: FORMS[nearest] ?: return emptyList()
            return found.split('|').map { ShortForm(it.substringBefore(':').toInt(), it.substringAfter(':')) }
        }
    }
}

// The short decimal formats of the Unicode CLDR 48, as power:suffix. Languages that put the word first are left out.
private val FORMS: Map<String, String> by lazy {
    mapOf(
        "en" to "3:K|6:M|9:B|12:T",
        "en-IN" to "3:K|5:L|7:Cr",
        "de" to "6:\u00a0Mio.|9:\u00a0Mrd.|12:\u00a0Bio.",
        "fr" to "3:\u00a0k|6:\u00a0M|9:\u00a0Md|12:\u00a0Bn",
        "fr-CA" to "3:\u00a0k|6:\u00a0M|9:\u00a0G|12:\u00a0T",
        "es" to "3:\u00a0mil|6:\u00a0M|12:\u00a0B",
        "es-419" to "3:\u00a0k|6:\u00a0M|12:\u00a0B",
        "it" to "3:K|6:\u00a0Mln|9:\u00a0Mld|12:\u00a0Bln",
        "pt" to "3:\u00a0mil|6:\u00a0mi|9:\u00a0bi|12:\u00a0tri",
        "pt-PT" to "3:\u00a0mil|6:\u00a0M|9:\u00a0mM|12:\u00a0Bi",
        "nl" to "3:K|6:\u00a0mln.|9:\u00a0mld.|12:\u00a0bln.",
        "sv" to "3:\u00a0tn|6:\u00a0mn|9:\u00a0md|12:\u00a0bn",
        "da" to "3:\u00a0t|6:\u00a0mio.|9:\u00a0mia.|12:\u00a0bio.",
        "nb" to "3:k|6:\u00a0mill.|9:\u00a0mrd.|12:\u00a0bill.",
        "no" to "3:k|6:\u00a0mill.|9:\u00a0mrd.|12:\u00a0bill.",
        "nn" to "3:k|6:\u00a0mill.|9:\u00a0mrd.|12:\u00a0bill.",
        "fi" to "3:\u00a0t.|6:\u00a0milj.|9:\u00a0mrd.|12:\u00a0bilj.",
        "pl" to "3:\u00a0tys.|6:\u00a0mln|9:\u00a0mld|12:\u00a0bln",
        "cs" to "3:\u00a0tis.|6:\u00a0mil.|9:\u00a0mld.|12:\u00a0bil.",
        "sk" to "3:\u00a0tis.|6:\u00a0mil.|9:\u00a0mld.|12:\u00a0bil.",
        "hu" to "3:\u00a0E|6:\u00a0M|9:\u00a0Mrd|12:\u00a0B",
        "ro" to "3:\u00a0K|6:\u00a0mil.|9:\u00a0mld.|12:\u00a0tril.",
        "bg" to "3:\u00a0\u0445\u0438\u043b.|6:\u00a0\u043c\u043b\u043d.|9:\u00a0\u043c\u043b\u0440\u0434.|12:\u00a0\u0442\u0440\u043b\u043d.",
        "el" to "3:\u00a0\u03c7\u03b9\u03bb.|6:\u00a0\u03b5\u03ba.|9:\u00a0\u03b4\u03b9\u03c3.|12:\u00a0\u03c4\u03c1\u03b9\u03c3.",
        "ru" to "3:\u00a0\u0442\u044b\u0441.|6:\u00a0\u043c\u043b\u043d|9:\u00a0\u043c\u043b\u0440\u0434|12:\u00a0\u0442\u0440\u043b\u043d",
        "uk" to "3:\u00a0\u0442\u0438\u0441.|6:\u00a0\u043c\u043b\u043d|9:\u00a0\u043c\u043b\u0440\u0434|12:\u00a0\u0442\u0440\u043b\u043d",
        "be" to "3:\u00a0\u0442\u044b\u0441.|6:\u00a0\u043c\u043b\u043d|9:\u00a0\u043c\u043b\u0440\u0434|12:\u00a0\u0442\u0440\u043b\u043d",
        "tr" to "3:\u00a0B|6:\u00a0Mn|9:\u00a0Mr|12:\u00a0Tn",
        "az" to "3:K|6:\u00a0mln|9:\u00a0mlrd|12:\u00a0trln",
        "ar" to "3:\u00a0\u0623\u0644\u0641|6:\u00a0\u0645\u0644\u064a\u0648\u0646|9:\u00a0\u0645\u0644\u064a\u0627\u0631|12:\u00a0\u062a\u0631\u0644\u064a\u0648\u0646",
        "he" to "3:K|6:M|9:B|12:T",
        "fa" to "3:\u00a0\u0647\u0632\u0627\u0631|6:\u00a0\u0645\u06cc\u0644\u06cc\u0648\u0646|9:\u00a0\u0645\u06cc\u0644\u06cc\u0627\u0631\u062f|12:\u00a0\u062a\u0631\u06cc\u0644\u06cc\u0648\u0646",
        "hi" to "3:\u00a0\u0939\u091c\u093c\u093e\u0930|5:\u00a0\u0932\u093e\u0916|7:\u00a0\u0915\u0970|9:\u00a0\u0905\u0970|11:\u00a0\u0916\u0970",
        "id" to "3:\u00a0rb|6:\u00a0jt|9:\u00a0M|12:\u00a0T",
        "ms" to "3:K|6:J|9:B|12:T",
        "vi" to "3:\u00a0N|6:\u00a0Tr|9:\u00a0T|12:\u00a0NT",
        "th" to "3:K|6:M|9:B|12:T",
        "ja" to "4:\u4e07|8:\u5104|12:\u5146",
        "ko" to "3:\ucc9c|4:\ub9cc|8:\uc5b5|12:\uc870",
        "zh" to "4:\u4e07|8:\u4ebf|12:\u4e07\u4ebf",
        "zh-Hant" to "4:\u842c|8:\u5104|12:\u5146",
        "zh-TW" to "4:\u842c|8:\u5104|12:\u5146",
        "zh-HK" to "3:K|6:M|9:B|12:T",
        "ca" to "3:\u00a0k|6:\u00a0M|9:\u00a0kM|12:\u00a0B",
        "hr" to "3:\u00a0tis.|6:\u00a0mil.|9:\u00a0mlr.|12:\u00a0bil.",
        "sl" to "3:\u00a0tis.|6:\u00a0mio.|9:\u00a0mrd.|12:\u00a0bil.",
        "lt" to "3:\u00a0t\u016bkst.|6:\u00a0mln.|9:\u00a0mlrd.|12:\u00a0trln.",
        "lv" to "3:\u00a0t\u016bkst.|6:\u00a0milj.|9:\u00a0mljrd.|12:\u00a0trilj.",
        "et" to "3:\u00a0tuh|6:\u00a0mln|9:\u00a0mld|12:\u00a0trln",
        "fil" to "3:K|6:M|9:B|12:T",
    )
}
