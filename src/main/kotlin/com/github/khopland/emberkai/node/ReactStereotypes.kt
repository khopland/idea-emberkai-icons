package com.github.khopland.emberkai.node

import com.github.khopland.emberkai.core.FileContentCache
import com.github.khopland.emberkai.stereotypes.ClassStereotype
import com.github.khopland.emberkai.stereotypes.StereotypeMatch
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile

/**
 * The roles files play in a React front end: TanStack Router routes and layouts, forms, TanStack Query
 * hooks and custom hooks, stores, contexts, design-system wrappers, and browser end-to-end tests. As with [NodeStereotypes], a library's
 * function only counts when it is imported from that library, and files are read only in packages that
 * depend on one of them.
 */
internal object ReactStereotypes {
    private const val PLAYWRIGHT = "@playwright/test"
    private const val CYPRESS = "cypress"
    private val PACKAGES = setOf(
        "react", "@tanstack/react-router", "@tanstack/react-start", "@tanstack/react-query", "@tanstack/react-form",
        PLAYWRIGHT, CYPRESS,
    )

    private val TANSTACK_ROUTER = setOf("@tanstack/react-router")
    private val ROUTERS = TANSTACK_ROUTER + setOf("react-router", "react-router-dom")
    private val ROOT_ROUTES = setOf("createRootRoute", "createRootRouteWithContext")
    private val ROUTES = setOf("createFileRoute", "createLazyFileRoute", "createRoute", "createLazyRoute")

    private val FORMS = setOf("@tanstack/react-form", "@tanstack/react-form-start", "react-hook-form")
    private val QUERY = setOf("@tanstack/react-query")
    private val QUERY_HOOKS = setOf(
        "useQuery", "useSuspenseQuery", "useInfiniteQuery", "useSuspenseInfiniteQuery", "useQueries", "useSuspenseQueries",
        "useMutation",
    )
    private val QUERY_OPTIONS = setOf("queryOptions", "infiniteQueryOptions", "mutationOptions")

    /** A hook the file defines and exports; a barrel's `export { useOrders } from` defines none. */
    private val EXPORTED_HOOK = Regex(
        """\bexport\s+(?:default\s+)?(?:(?:async\s+)?function\s+|const\s+)?(use\p{Lu}[\w$]*)""" +
            """|\bexport\s*\{[^}]*\b(use\p{Lu}[\w$]*)[^}]*}(?!\s*from\b)""",
    )

    /** What defines a store, by the libraries that supply it. */
    private val STORES = listOf(
        setOf("create", "createStore", "createWithEqualityFn") to setOf("zustand", "zustand/vanilla", "zustand/traditional"),
        setOf("createSlice", "configureStore") to setOf("@reduxjs/toolkit"),
        setOf("createStore", "combineReducers", "legacy_createStore") to setOf("redux"),
        setOf("atom", "atomWithStorage", "atomWithReducer", "atomFamily") to setOf("jotai", "jotai/utils", "jotai-family", "recoil"),
        setOf("makeAutoObservable", "makeObservable") to setOf("mobx"),
        setOf("proxy") to setOf("valtio"),
        setOf("createStore") to setOf("@xstate/store", "@xstate/store-react", "@tanstack/react-store", "@tanstack/store"),
    )
    private val TANSTACK_STORE = setOf("@tanstack/react-store", "@tanstack/store")
    private val CONTEXTS = setOf("react", "use-context-selector")
    private val JSX = Regex("""</[\w.]*>|/>""")

    /** Component libraries whose package name does not say so; see [isDesignSystem] for the ones that do. */
    private val COMPONENT_LIBRARIES = setOf("antd", "react-bootstrap")
    private val COMPONENT_LIBRARY_SCOPES = setOf("@mui", "@headlessui", "@mantine", "@fluentui")
    private val DESIGN_SYSTEM_WORDS = setOf("ui", "ds", "design", "designsystem", "designsystemet", "components")
    private val NAME_SEPARATOR = Regex("[@/._-]+")

    /** `ComponentProps<typeof Button>` and its variants, and `styled(Button)`. */
    private val PROPS_OF = Regex("""\bComponentProps(?:WithoutRef|WithRef)?\s*<\s*typeof\s+([\w$]+)""")
    private val STYLED = Regex("""\bstyled\(\s*([\w$]+)""")
    private val SPREAD_PROPS = Regex("""<([\w$]+)(?:\.[\w$]+)?\s[^<]*?\{\s*\.\.\.""")

    private val TEST_NAME = Regex("""\.(?:test|spec|e2e|e2e-spec|cy)$""")
    private val STORY_NAME = Regex("""\.(?:stories|story)$""")
    private val E2E_FOLDERS = setOf("e2e", "e2e-tests", "playwright")
    private val CYPRESS_VISIT = Regex("""\bcy\.visit\(""")

    private val SOURCE_MATCH = Key.create<FileContentCache.Inspection<StereotypeMatch?>>("emberkai.reactStereotype")

    /** Whether [file] is a test by name, or by sitting in Jest's `__tests__` folder. */
    fun isTest(file: VirtualFile): Boolean =
        TEST_NAME.containsMatchIn(file.nameWithoutExtension) || file.parent?.name == "__tests__"

    /** Whether [nodePackage] holds React code, rather than a Node service or a browser test suite. */
    fun isReactPackage(nodePackage: NodePackage): Boolean = "react" in nodePackage.dependencies

    private fun isStory(file: VirtualFile): Boolean = STORY_NAME.containsMatchIn(file.nameWithoutExtension)

    fun match(file: VirtualFile, nodePackage: NodePackage): StereotypeMatch? {
        if (!nodePackage.dependsOnAny(PACKAGES)) return null
        endToEndByPath(file, nodePackage)?.let { return it }
        val match = if (FileContentCache.mayLoad()) {
            FileContentCache.inspect(file, SOURCE_MATCH, null, ::analyze)
        } else {
            FileContentCache.peek(file, SOURCE_MATCH)?.value
        }
        // Names decide outside the cache, which only follows content. Fixtures import Playwright's test too.
        return match?.takeIf { (it.stereotype == ClassStereotype.E2E_TEST) == TEST_NAME.containsMatchIn(file.nameWithoutExtension) }
            ?.takeUnless { isStory(file) }
    }

    /** Specs in an end-to-end folder, which often import `test` from the project's own fixtures. */
    private fun endToEndByPath(file: VirtualFile, nodePackage: NodePackage): StereotypeMatch? {
        val name = file.nameWithoutExtension
        if (!TEST_NAME.containsMatchIn(name)) return null
        val folders = VfsUtilCore.getRelativePath(file, nodePackage.root)?.split('/')?.dropLast(1) ?: return null
        // Nx names the package itself, such as web-e2e.
        val inEndToEndFolder = (folders + nodePackage.root.name).any { it in E2E_FOLDERS || it.endsWith("-e2e") }
        return when {
            !inEndToEndFolder -> null
            name.endsWith(".cy") -> endToEnd("Cypress").takeIf { CYPRESS in nodePackage.dependencies }
            else -> endToEnd("Playwright").takeIf { PLAYWRIGHT in nodePackage.dependencies }
        }
    }

    private fun endToEnd(tool: String) = StereotypeMatch(ClassStereotype.E2E_TEST, tool)

    /** The role [source] plays. A route that renders an outlet is a layout, and a route that owns a form is a route. */
    internal fun analyze(source: String): StereotypeMatch? {
        val text = NodeStereotypes.withoutComments(source)
        if (CYPRESS_VISIT.containsMatchIn(text)) return endToEnd("Cypress")
        val imports = ModuleImports.parse(text)
        if (imports.called(text, setOf("test"), setOf(PLAYWRIGHT)) != null) return endToEnd("Playwright")

        imports.called(text, ROOT_ROUTES, TANSTACK_ROUTER)?.let { return StereotypeMatch(ClassStereotype.LAYOUT, it) }
        if (imports.rendered(text, setOf("Outlet"), ROUTERS) != null) return StereotypeMatch(ClassStereotype.LAYOUT, "<Outlet />")
        imports.called(text, ROUTES, TANSTACK_ROUTER)?.let { return StereotypeMatch(ClassStereotype.ROUTE, it) }
        form(text, imports)?.let { return StereotypeMatch(ClassStereotype.FORM, it) }
        // Before contexts: shadcn/ui's compound components share state through a context of their own.
        designSystemComponent(text, imports)?.let { return StereotypeMatch(ClassStereotype.DESIGN_SYSTEM, "wraps $it") }
        imports.called(text, setOf("createContext"), CONTEXTS)?.let { return StereotypeMatch(ClassStereotype.CONTEXT, it) }
        store(text, imports)?.let { return StereotypeMatch(ClassStereotype.STORE, it) }
        queryHook(text, imports)?.let { return StereotypeMatch(ClassStereotype.QUERY_HOOK, it) }
        return customHook(text)?.let { StereotypeMatch(ClassStereotype.HOOK, it) }
    }

    /** A module that defines client state; a component with an atom of its own is still a component. */
    private fun store(text: String, imports: ModuleImports): String? {
        val definition = STORES.firstNotNullOfOrNull { (names, modules) -> imports.called(text, names, modules) }
            ?: imports.used(text, setOf("Store"), { it in TANSTACK_STORE }, NEW)?.let { "new Store" }
        return definition?.takeUnless { JSX.containsMatchIn(text) }
    }

    /** The first hook a file without components exports. React itself goes by the `use` prefix. */
    private fun customHook(text: String): String? =
        EXPORTED_HOOK.find(text)?.takeUnless { JSX.containsMatchIn(text) }?.let { hook -> hook.groupValues.drop(1).first(String::isNotEmpty) }

    private fun form(text: String, imports: ModuleImports): String? =
        imports.called(text, setOf("useForm"), FORMS)
            ?: imports.called(text, setOf("useFormik"), setOf("formik"))
            ?: imports.rendered(text, setOf("Formik"), setOf("formik"))?.let { "<Formik>" }
            // TanStack Form's createFormHook gives each project its own useAppForm, imported from anywhere.
            ?: imports.used(text, setOf("useAppForm"), { true }, CALL)

    /** An exported hook around a query or mutation, or a module of shared query options. */
    private fun queryHook(text: String, imports: ModuleImports): String? =
        if (EXPORTED_HOOK.containsMatchIn(text)) {
            imports.called(text, QUERY_HOOKS, QUERY)
        } else {
            imports.called(text, QUERY_OPTIONS, QUERY)?.takeUnless { JSX.containsMatchIn(text) }
        }

    /**
     * The design-system component whose props this file passes through. Any screen uses such components;
     * only a wrapper takes their props as its own.
     */
    private fun designSystemComponent(text: String, imports: ModuleImports): String? {
        val components = imports.namesFrom(::isDesignSystem)
        if (components.isEmpty()) return null
        (PROPS_OF.findAll(text) + STYLED.findAll(text)).map { it.groupValues[1] }.firstOrNull { it in components }?.let { return it }
        return SPREAD_PROPS.findAll(text).map { it.groupValues[1] }.firstOrNull { it in components && "${it}Props" in components }
    }

    /** A known component library, a package named like one (`@acme/ui`, `@navikt/ds-react`), or shadcn's `components/ui`. */
    internal fun isDesignSystem(module: String): Boolean {
        if ("/components/ui/" in module) return true
        // Relative paths and the usual path aliases name the project's own files.
        if (module.startsWith('.') || module.startsWith("@/") || module.startsWith('~') || module.startsWith('#')) return false
        val parts = module.split('/')
        val name = if (module.startsWith('@')) parts.take(2).joinToString("/") else parts.first()
        return parts.first() in COMPONENT_LIBRARY_SCOPES || name in COMPONENT_LIBRARIES ||
            name.lowercase().split(NAME_SEPARATOR).any { it in DESIGN_SYSTEM_WORDS }
    }

    private const val CALL = """\b%s\s*[<(]"""
    private const val NEW = """\bnew\s+%s\s*[<(]"""
    private const val ELEMENT = """<%s[\s/>]"""

    private fun ModuleImports.called(text: String, names: Set<String>, modules: Set<String>): String? =
        used(text, names, { it in modules }, CALL)

    private fun ModuleImports.rendered(text: String, names: Set<String>, modules: Set<String>): String? =
        used(text, names, { it in modules }, ELEMENT)

    /** The first of [names] that [text] imports from a fitting module and uses as [usage] describes. */
    private fun ModuleImports.used(text: String, names: Set<String>, module: (String) -> Boolean, usage: String): String? =
        spellings(names, module).firstOrNull { (local, _) -> Regex(usage.replace("%s", Regex.escape(local))).containsMatchIn(text) }?.second
}
