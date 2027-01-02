package com.github.khopland.emberkai.lens

import com.github.khopland.emberkai.core.FileContentCache
import com.github.khopland.emberkai.node.NodePackages
import com.github.khopland.emberkai.node.NodeStereotypes
import com.github.khopland.emberkai.node.ReactStereotypes
import com.github.khopland.emberkai.python.PythonStereotypes
import com.github.khopland.emberkai.scopes.EmberkaiScope
import com.github.khopland.emberkai.stereotypes.ClassStereotype
import com.github.khopland.emberkai.stereotypes.ClassStereotypes
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.VirtualFile
import java.util.Locale

/**
 * One feature from the database to the screen: its migrations, entities, repositories, services,
 * controllers, listeners, jobs, and DTOs, its React code, and its tests, in every package of a monorepo. A file belongs to the feature when its own name says so, when it sits in
 * a folder named after the feature, or, for a migration, when it touches the feature's tables.
 */
internal data class VerticalSliceLens(val feature: FeatureName) : Lens {
    override val displayName: String get() = "Vertical slice: ${feature.label}"

    override fun contains(file: VirtualFile, project: Project): Boolean {
        if (file.isDirectory || "/node_modules/" in file.path) return false
        // Names are compared before roles, which may need stubs or file content.
        return when (file.extension?.lowercase(Locale.ROOT)) {
            in MIGRATION_EXTENSIONS -> EmberkaiScope.MIGRATIONS.contains(file, project) &&
                (migrates(file) || inFeatureFolder(file, project))
            in JVM_EXTENSIONS -> belongs(file, project) &&
                (hasLayerName(file) || isJvmTest(file, project) ||
                    ClassStereotypes.fileStereotype(file, project)?.stereotype in LAYERS)
            in NODE_EXTENSIONS -> NodeStereotypes.isCandidate(file) && belongs(file, project) && isNodeMember(file, project)
            in FRONT_END_EXTENSIONS -> belongs(file, project) && inReactPackage(file, project)
            "py" -> belongs(file, project) &&
                (hasLayerName(file) || PythonStereotypes.isTestModule(file.name) ||
                    PythonStereotypes.match(file, project)?.stereotype in LAYERS)
            else -> false
        }
    }

    private fun belongs(file: VirtualFile, project: Project): Boolean =
        nameParts(file.nameWithoutExtension).any { feature.leads(FeatureName.words(it)) } || inFeatureFolder(file, project)

    private fun inFeatureFolder(file: VirtualFile, project: Project): Boolean =
        folders(file, project).any { !isParameter(it.name) && feature.names(FeatureName.words(it.name)) }

    /** By the tables a migration touches; its file name decides only when it names none, such as a seed script. */
    private fun migrates(file: VirtualFile): Boolean {
        val tables = MigrationTables.of(file)
        return if (tables.isEmpty()) feature.occursIn(FeatureName.words(file.nameWithoutExtension))
        else tables.any { feature.leads(FeatureName.words(it)) }
    }

    /**
     * Everything in a React package: besides components, a feature is spread over hooks, stores, contexts,
     * API clients, schemas, types, helpers, and stories, which share no naming convention. Elsewhere, the
     * layers of a NestJS service, tests, and the contracts that front and back end share.
     */
    private fun isNodeMember(file: VirtualFile, project: Project): Boolean {
        if (file.extension?.lowercase(Locale.ROOT) in JSX_EXTENSIONS || ReactStereotypes.isTest(file)) return true
        if (hasLayerName(file) || isSharedContract(file) || inReactPackage(file, project)) return true
        val stereotype = NodeStereotypes.match(file, project)?.stereotype ?: return false
        return stereotype in LAYERS || stereotype.isReact
    }

    private fun inReactPackage(file: VirtualFile, project: Project): Boolean =
        NodePackages.nearest(file, project)?.let(ReactStereotypes::isReactPackage) == true

    /** `order.schema.ts`, `orderTypes.ts`, `ordersApi.ts`, or `schemas/order.ts`, often in a package without React. */
    private fun isSharedContract(file: VirtualFile): Boolean =
        FeatureName.words(file.nameWithoutExtension).lastOrNull()?.let(FeatureName::stem) in CONTRACT_STEMS ||
            file.parent?.name?.lowercase(Locale.ROOT)?.let(FeatureName::stem) in CONTRACT_STEMS

    /**
     * `OrderDto`, `CreateOrderRequest`, `order.dto.ts`, or any file in a `dto` folder; and `OrderService`,
     * `OrderRepository`, or `OrderEntity` without an annotation, as interfaces and plain classes have none.
     */
    private fun hasLayerName(file: VirtualFile): Boolean {
        val words = FeatureName.words(file.nameWithoutExtension).map(FeatureName::stem)
        return (if (words.lastOrNull() == "impl") words.dropLast(1) else words).lastOrNull() in LAYER_STEMS ||
            file.parent?.name?.lowercase(Locale.ROOT) in DTO_FOLDERS
    }

    /** Anything in a test root, such as the feature's fixtures, and tests by name where no root is marked. */
    private fun isJvmTest(file: VirtualFile, project: Project): Boolean =
        ProjectFileIndex.getInstance(project).isInTestSourceContent(file) ||
            FeatureName.words(file.nameWithoutExtension).lastOrNull() in JVM_TEST_WORDS

    companion object {
        private val MIGRATION_EXTENSIONS = setOf("sql", "xml", "yaml", "yml", "json")
        private val JVM_EXTENSIONS = setOf("java", "kt")
        private val JSX_EXTENSIONS = setOf("tsx", "jsx")
        private val NODE_EXTENSIONS = JSX_EXTENSIONS + setOf("ts", "mts", "cts", "js", "mjs", "cjs")
        private val LAYERS = setOf(
            ClassStereotype.WEB, ClassStereotype.LISTENER, ClassStereotype.SCHEDULED, ClassStereotype.SERVICE, ClassStereotype.REPOSITORY,
            ClassStereotype.ENTITY, ClassStereotype.CONTAINER_TEST, ClassStereotype.APPLICATION_TEST, ClassStereotype.SLICE_TEST,
        )
        private val LAYER_STEMS = setOf("dto", "request", "response", "payload", "service", "repository", "entity")
            .mapTo(HashSet(), FeatureName::stem)
        private val CONTRACT_STEMS = setOf("schema", "type", "contract", "api", "client").mapTo(HashSet(), FeatureName::stem)

        /** Styles and GraphQL operations that sit beside components. */
        private val FRONT_END_EXTENSIONS = setOf("css", "scss", "sass", "less", "graphql", "gql", "mdx")
        private val JVM_TEST_WORDS = setOf("test", "tests", "it", "spec")
        private val DTO_FOLDERS = setOf("dto", "dtos")

        /** Folders whose children are features, in the layouts React code bases use. */
        private val FEATURE_CONTAINERS = setOf("features", "feature", "modules", "domains", "slices")

        /** Folders that say what kind of files they hold, or where a package's sources start, rather than what they are about. */
        private val STRUCTURAL_FOLDERS = setOf(
            "src", "app", "apps", "main", "test", "tests", "e2e", "java", "kotlin", "resources", "com", "org", "io", "no", "db",
            "packages", "libs", "lib", "services", "web", "frontend", "backend", "client", "server", "api", "common", "shared",
            "core", "components", "component", "ui", "hooks", "routes", "route", "pages", "views", "layouts", "forms", "queries",
            "mutations", "dto", "dtos", "types", "utils", "styles", "assets", "public", "controller", "controllers", "rest",
            "service", "repository", "repositories", "domain", "model", "models", "entity", "entities", "migration", "migrations",
            "config", "stores", "store", "contexts", "context", "providers", "schemas", "contracts", "clients", "state", "helpers", "mocks",
            "stories", "jobs", "listeners",
        ) + FEATURE_CONTAINERS

        /**
         * The lens for the feature [file] belongs to, or null when nothing names one. Requires a read
         * action. The guess is shown in the menu before it is used, so a wrong one costs a second look.
         */
        fun forSelection(file: VirtualFile, project: Project): VerticalSliceLens? {
            if ("/node_modules/" in file.path || !ProjectFileIndex.getInstance(project).isInContent(file)) return null
            val feature = if (file.isDirectory) directoryFeature(file, project) else fileFeature(file, project)
            return feature?.let(::VerticalSliceLens)
        }

        private fun fileFeature(file: VirtualFile, project: Project): FeatureName? {
            val parts = nameParts(file.nameWithoutExtension).map(FeatureName::words)
            val byName = { parts.firstNotNullOfOrNull(FeatureName::within) }
            val byNameLoosely = { parts.firstNotNullOfOrNull(FeatureName::withinLoosely) }
            return when (file.extension?.lowercase(Locale.ROOT)) {
                in MIGRATION_EXTENSIONS -> MigrationTables.takeIf { EmberkaiScope.MIGRATIONS.contains(file, project) }
                    ?.of(file)?.firstOrNull()?.let { FeatureName.withinLoosely(FeatureName.words(it)) }
                in JVM_EXTENSIONS, "py" -> byName() ?: byNameLoosely() ?: folderFeature(file, project)
                in NODE_EXTENSIONS, in FRONT_END_EXTENSIONS -> containedFeature(file, project) ?: byName() ?: folderFeature(file, project) ?: byNameLoosely()
                else -> null
            }
        }

        /** Only folders that hold code, so `docs/` and `gradle/` offer nothing. */
        private fun directoryFeature(directory: VirtualFile, project: Project): FeatureName? {
            val holdsCode = ProjectFileIndex.getInstance(project).isInSourceContent(directory) ||
                NodePackages.nearest(directory, project)?.let { it.root != directory } == true
            if (!holdsCode) return null
            return containedFeature(directory, project) ?: folderFeature(directory, project)
        }

        /** The folder directly inside `features/` or the like; the innermost, should they nest. */
        private fun containedFeature(file: VirtualFile, project: Project): FeatureName? =
            folders(file, project)
                .firstOrNull { it.parent?.name?.lowercase(Locale.ROOT) in FEATURE_CONTAINERS }
                ?.let { FeatureName.of(FeatureName.words(it.name)) }

        /** The nearest folder whose name says what its files are about. */
        private fun folderFeature(file: VirtualFile, project: Project): FeatureName? =
            folders(file, project)
                .filterNot { isParameter(it.name) || it.name.trimStart('-', '_').lowercase(Locale.ROOT) in STRUCTURAL_FOLDERS }
                .firstOrNull()
                ?.let { FeatureName.of(FeatureName.words(it.name)) }

        /** [file]'s folders, innermost first and with [file] itself if it is one, inside the project folder. */
        private fun folders(file: VirtualFile, project: Project): Sequence<VirtualFile> {
            val projectRoot = project.guessProjectDir()
            val index = ProjectFileIndex.getInstance(project)
            return generateSequence(if (file.isDirectory) file else file.parent) { it.parent }
                .takeWhile { it != projectRoot && index.isInContent(it) }
        }

        /** The dot-separated parts of a name that can say what it is about: `orders` and `edit` in `_app.orders.$id.edit`. */
        private fun nameParts(name: String): List<String> = name.split('.').filterNot { it.startsWith('_') || isParameter(it) }

        /** `$orderId` and `[id]`, which name a route's parameter. */
        private fun isParameter(name: String): Boolean = '$' in name || '[' in name
    }
}

/** The tables a SQL migration or Liquibase changelog creates, changes, or fills, in order. */
internal object MigrationTables {
    private const val NAME = """(?:["`\[]?[\p{L}\d_]+["`\]]?\.)*["`\[]?([\p{L}_][\p{L}\d_]*)"""
    private val COMMENT = Regex("""--[^\n]*|/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
    private val STATEMENT = Regex(
        listOf(
            """\b(?:create|alter|drop)\s+(?:(?:or\s+replace|global|local|temporary|temp|unlogged|materialized)\s+)*""" +
                """(?:table|view)\s+(?:if\s+(?:not\s+)?exists\s+)?(?:only\s+)?$NAME""",
            """\b(?:insert\s+into|delete\s+from|truncate\s+table)\s+$NAME""",
            """\bupdate\s+$NAME\s+set\b""",
            """\bcreate\s+(?:unique\s+)?index\b[^;]*?\bon\s+(?:only\s+)?$NAME""",
            // Liquibase XML, YAML, and JSON. A foreign key's referencedTableName is another table's business.
            """\b(?:baseT|t)ableName["']?\s*[:=]\s*["']?$NAME""",
        ).joinToString("|"),
        RegexOption.IGNORE_CASE,
    )
    private val TABLES = Key.create<FileContentCache.Inspection<List<String>>>("emberkai.migrationTables")

    fun of(file: VirtualFile): List<String> = FileContentCache.inspect(file, TABLES, emptyList(), ::parse)

    internal fun parse(text: String): List<String> =
        STATEMENT.findAll(COMMENT.replace(text, " "))
            .mapNotNull { statement -> statement.groupValues.drop(1).firstOrNull(String::isNotEmpty) }
            .distinct()
            .toList()
}
