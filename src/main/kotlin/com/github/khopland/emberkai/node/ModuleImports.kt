package com.github.khopland.emberkai.node

/**
 * The names a TypeScript or JavaScript source imports, by the name it uses for them, read with patterns
 * from text whose comments are already blanked out. Nothing is resolved: a module is the string in the
 * import statement.
 */
internal class ModuleImports private constructor(
    /** Local name to imported name and module. A default import's imported name is `default`. */
    private val named: Map<String, Pair<String, String>>,
    /** Local name of an `import * as` to its module. */
    private val namespaces: Map<String, String>,
) {
    fun isEmpty(): Boolean = named.isEmpty() && namespaces.isEmpty()

    /** The imported name and module behind [name], or behind [name]`.`[member] when [member] is not empty. */
    fun resolve(name: String, member: String = ""): Pair<String, String>? =
        if (member.isEmpty()) named[name] else namespaces[name]?.let { member to it }

    /**
     * How the source spells each import whose name is in [names] and whose module passes [module], with that
     * name. Members of a default import count too, as in `React.createContext`.
     */
    fun spellings(names: Set<String>, module: (String) -> Boolean): List<Pair<String, String>> =
        named.filterValues { (imported, from) -> imported in names && module(from) }.map { (local, source) -> local to source.first } +
            (namespaces.filterValues(module).keys + named.filterValues { (imported, from) -> imported == "default" && module(from) }.keys)
                .flatMap { owner -> names.map { "$owner.$it" to it } }

    /** Local names bound to something from a module that passes [module]. */
    fun namesFrom(module: (String) -> Boolean): Set<String> =
        named.filterValues { module(it.second) }.keys + namespaces.filterValues(module).keys

    companion object {
        private val NAMED_IMPORT =
            Regex("""\bimport\s+(?:type\s+)?(?:[\w$]+\s*,\s*)?\{([^}]*)}\s*from\s*['"]([^'"]+)['"]""")
        private val DEFAULT_IMPORT =
            Regex("""\bimport\s+(?:type\s+)?([\w$]+)\s*(?:,\s*\{[^}]*}\s*|,\s*\*\s+as\s+[\w$]+\s+|\s)from\s*['"]([^'"]+)['"]""")
        private val NAMESPACE_IMPORT = Regex("""\bimport\s+\*\s+as\s+([\w$]+)\s+from\s*['"]([^'"]+)['"]""")
        private val REQUIRE = Regex("""\b(?:const|let|var)\s*\{([^}]*)}\s*=\s*require\(\s*['"]([^'"]+)['"]\s*\)""")
        private val ALIAS = Regex("""\s+as\s+""")
        private val REQUIRE_ALIAS = Regex("""\s*:\s*""")

        fun parse(text: String): ModuleImports {
            val named = HashMap<String, Pair<String, String>>()
            for (statement in DEFAULT_IMPORT.findAll(text)) {
                named[statement.groupValues[1]] = "default" to statement.groupValues[2]
            }
            for (statement in NAMED_IMPORT.findAll(text) + REQUIRE.findAll(text)) {
                val module = statement.groupValues[2]
                val separator = if (statement.value.startsWith("import")) ALIAS else REQUIRE_ALIAS
                for (specifier in statement.groupValues[1].split(',')) {
                    val parts = specifier.trim().removePrefix("type ").split(separator)
                    val imported = parts.first().trim()
                    if (imported.isNotEmpty()) named[parts.last().trim()] = imported to module
                }
            }
            val namespaces = NAMESPACE_IMPORT.findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
            return ModuleImports(named, namespaces)
        }
    }
}
