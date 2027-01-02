package com.github.khopland.emberkai.lens

/**
 * What a feature is called, such as `orders`, however a layer spells it: `OrderController`,
 * `create-order.dto.ts`, `useOrders`, or the table `order_lines`. Names compare by word stems, so
 * singular and plural are the same feature.
 */
internal class FeatureName private constructor(val label: String, private val stems: List<String>) {
    /** Whether [words], such as a file's name, are about this feature: it comes first, after any `create`, `use`, or `get`. */
    fun leads(words: List<String>): Boolean {
        val candidate = words.map(::stem)
        val prefixes = candidate.takeWhile { it in LEADING_STEMS }.size
        return (0..prefixes).any { candidate.drop(it).take(stems.size) == stems }
    }

    /** Whether [words] are exactly this feature, as a folder named after it is. */
    fun names(words: List<String>): Boolean = words.size == stems.size && words.map(::stem) == stems

    /** Whether this feature appears anywhere in [words], such as `add_status_to_orders`. */
    fun occursIn(words: List<String>): Boolean = words.map(::stem).windowed(stems.size).any { it == stems }

    override fun equals(other: Any?): Boolean = other is FeatureName && other.stems == stems

    override fun hashCode(): Int = stems.hashCode()

    override fun toString(): String = label

    companion object {
        /** Endings in `s` that are not a plural. First, since the sets below are built with [stem]. */
        private val SINGULAR_ENDINGS = listOf("ss", "us", "is")

        /** "DTOs" first, since camel case would split it into "DT" and "Os". */
        private val WORD = Regex("""DTOs?|\p{Lu}+(?!\p{Ll})|\p{Lu}?\p{Ll}+|\d+""")

        /** What a file does to the feature, or which API it does it for; `t_` and `tbl_` are table prefixes. */
        private val LEADING_STEMS = setOf(
            "use", "create", "add", "new", "update", "edit", "patch", "upsert", "save", "delete", "remove", "get", "find",
            "fetch", "load", "list", "search", "view", "show", "manage", "all", "my", "api", "rest", "admin", "internal",
            "public", "test", "mock", "with", "set", "format", "parse", "validate", "prefetch", "handle", "is", "has", "can",
            "v", "t", "tbl",
        ).mapTo(HashSet(), ::stem)

        /** What kind of file it is, in any layer. */
        private val ARCHITECTURE_STEMS = setOf(
            "controller", "resource", "endpoint", "handler", "resolver", "router", "route", "api", "rest", "service", "impl",
            "repository", "dao", "entity", "mapper", "dto", "request", "response", "payload", "test", "tests", "it", "spec",
            "schema", "schemas", "type", "types", "util", "utils", "helper", "helpers", "hook", "hooks", "query", "queries",
            "mutation", "mutations", "option", "options", "module", "index", "page", "layout", "constants", "stories", "view",
            "views", "models", "config", "main", "app",
        ).mapTo(HashSet(), ::stem)

        /** Which piece of a screen it is, or of the state and data behind one. */
        private val INTERFACE_STEMS = setOf(
            "form", "table", "list", "item", "row", "card", "detail", "overview", "dialog", "modal", "drawer", "panel", "tab",
            "section", "header", "footer", "sidebar", "nav", "menu", "button", "input", "field", "select", "picker", "badge",
            "icon", "screen", "container", "provider", "context", "columns", "filter", "skeleton", "wrapper", "toolbar",
            "store", "slice", "state", "reducer", "action", "selector", "atom", "machine", "key", "loader", "client", "validator",
            "validation", "mock", "fixture", "style",
        ).mapTo(HashSet(), ::stem)

        /** Lowercase words of a camel-case, kebab-case, or snake-case [name]. */
        fun words(name: String): List<String> = WORD.findAll(name).map { it.value.lowercase() }.toList()

        fun of(words: List<String>): FeatureName? = if (words.isEmpty()) null else FeatureName(words.joinToString(" "), words.map(::stem))

        /** The feature in a file's [words] once what the file is and does is left out, or null when nothing else is left. */
        fun within(words: List<String>): FeatureName? = of(subject(words).dropLastWhile { stem(it) in INTERFACE_STEMS })

        /** Like [within], but takes `Card` in `CardController` for a feature rather than a piece of a screen. */
        fun withinLoosely(words: List<String>): FeatureName? = within(words) ?: of(subject(words))

        private fun subject(words: List<String>): List<String> {
            val named = words.filterNot { it.first().isDigit() }.dropLastWhile { stem(it) in ARCHITECTURE_STEMS }
            val action = named.takeWhile { stem(it) in LEADING_STEMS }.size
            return named.drop(minOf(action, named.size - 1).coerceAtLeast(0))
        }

        /**
         * A key that singular and plural share, not a word: `cases` and `case` both become `cas`, and
         * `categories` and `category` both become `category`.
         */
        internal fun stem(word: String): String {
            val singular = if (word.length > 3 && word.endsWith('s') && SINGULAR_ENDINGS.none(word::endsWith)) word.dropLast(1) else word
            return when {
                singular.length > 3 && singular.endsWith("ie") -> singular.dropLast(2) + "y"
                singular.length > 3 && singular.endsWith('e') -> singular.dropLast(1)
                else -> singular
            }
        }
    }
}
