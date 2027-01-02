package com.github.khopland.emberkai.node

import com.github.khopland.emberkai.IconProviderTestCase
import com.github.khopland.emberkai.core.IconResolver
import com.github.khopland.emberkai.scopes.EmberkaiScope
import com.github.khopland.emberkai.stereotypes.ClassStereotype
import com.intellij.openapi.vfs.VirtualFile

internal class ReactStereotypesTest : IconProviderTestCase() {
    fun testRolesComeFromTheLibraryThatDefinesThem() {
        val cases = listOf(
            "import { createFileRoute } from '@tanstack/react-router'\nexport const Route = createFileRoute('/orders')({ component: Orders })"
                to (ClassStereotype.ROUTE to "createFileRoute"),
            "import * as Router from '@tanstack/react-router'\nexport const Route = Router.createLazyFileRoute('/')({})"
                to (ClassStereotype.ROUTE to "createLazyFileRoute"),
            "import { createFileRoute, Outlet } from '@tanstack/react-router'\nexport const Route = createFileRoute('/_app')({ component: () => <Outlet /> })"
                to (ClassStereotype.LAYOUT to "<Outlet />"),
            "import { createRootRouteWithContext } from '@tanstack/react-router'\nexport const Route = createRootRouteWithContext<Context>()({})"
                to (ClassStereotype.LAYOUT to "createRootRouteWithContext"),
            "import { Outlet } from 'react-router'\nexport const Shell = () => <main><Outlet/></main>"
                to (ClassStereotype.LAYOUT to "<Outlet />"),
            // A page that owns a form or runs a query is still a route.
            "import { createFileRoute } from '@tanstack/react-router'\nimport { useForm } from '@tanstack/react-form'\n" +
                "export const Route = createFileRoute('/new')({})\nfunction New() { const form = useForm({}) }"
                to (ClassStereotype.ROUTE to "createFileRoute"),
            "import { useForm } from '@tanstack/react-form'\nexport function OrderForm() { const form = useForm({}) }"
                to (ClassStereotype.FORM to "useForm"),
            "import { useForm as useRhf } from 'react-hook-form'\nexport function OrderForm() { const form = useRhf<Order>() }"
                to (ClassStereotype.FORM to "useForm"),
            "import { useAppForm } from '../form-context'\nexport function OrderForm() { const form = useAppForm({}) }"
                to (ClassStereotype.FORM to "useAppForm"),
            "import { Formik } from 'formik'\nexport const A = () => <Formik initialValues={{}}>x</Formik>"
                to (ClassStereotype.FORM to "<Formik>"),
            "import { useQuery } from '@tanstack/react-query'\nexport function useOrders() { return useQuery<Order[]>({}) }"
                to (ClassStereotype.QUERY_HOOK to "useQuery"),
            "import { useMutation } from '@tanstack/react-query'\nconst useCreateOrder = () => useMutation({})\nexport { useCreateOrder }"
                to (ClassStereotype.QUERY_HOOK to "useMutation"),
            "import { queryOptions } from '@tanstack/react-query'\nexport const ordersQuery = () => queryOptions({})"
                to (ClassStereotype.QUERY_HOOK to "queryOptions"),
            "import { Button as DsButton } from '@acme/ui'\nimport type { ComponentProps } from 'react'\n" +
                "export function Button(props: ComponentProps<typeof DsButton>) { return <DsButton {...props} /> }"
                to (ClassStereotype.DESIGN_SYSTEM to "wraps DsButton"),
            "import * as Dialog from '@radix-ui/react-dialog'\n" +
                "export const Content = (p: React.ComponentPropsWithoutRef<typeof Dialog.Content>) => <Dialog.Content {...p} />"
                to (ClassStereotype.DESIGN_SYSTEM to "wraps Dialog"),
            "import { Button, type ButtonProps } from '@navikt/ds-react'\n" +
                "export const Save = ({ busy, ...rest }: ButtonProps) => <Button loading={busy} {...rest}>Save</Button>"
                to (ClassStereotype.DESIGN_SYSTEM to "wraps Button"),
            "import Card from '@mui/material/Card'\nexport const Panel = styled(Card)({})"
                to (ClassStereotype.DESIGN_SYSTEM to "wraps Card"),
            "import { create } from 'zustand'\nexport const useCart = create<Cart>()((set) => ({}))" to (ClassStereotype.STORE to "create"),
            "import { createSlice } from '@reduxjs/toolkit'\nexport const cart = createSlice({})" to (ClassStereotype.STORE to "createSlice"),
            "import { atom } from 'jotai'\nexport const cartAtom = atom(0)" to (ClassStereotype.STORE to "atom"),
            "import { Store } from '@tanstack/react-store'\nexport const cart = new Store({})" to (ClassStereotype.STORE to "new Store"),
            "import { createContext, useContext } from 'react'\nconst Ctx = createContext<Cart | null>(null)\n" +
                "export const useCart = () => useContext(Ctx)\nexport const P = (p) => <Ctx.Provider value={p.v}>{p.children}</Ctx.Provider>"
                to (ClassStereotype.CONTEXT to "createContext"),
            "import React from 'react'\nexport const Theme = React.createContext('light')" to (ClassStereotype.CONTEXT to "createContext"),
            "import * as React from 'react'\nexport const Theme = React.createContext('light')" to (ClassStereotype.CONTEXT to "createContext"),
            // A compound component's own context leaves it a wrapper.
            "import * as React from 'react'\nimport * as Group from '@radix-ui/react-toggle-group'\nconst Ctx = React.createContext({})\n" +
                "export const G = (p: React.ComponentProps<typeof Group.Root>) => <Group.Root {...p} />"
                to (ClassStereotype.DESIGN_SYSTEM to "wraps Group"),
            "import { useEffect } from 'react'\nexport function useDebounce(v) { useEffect(() => {}) }" to (ClassStereotype.HOOK to "useDebounce"),
            "export const useAppDispatch = () => useStore().dispatch" to (ClassStereotype.HOOK to "useAppDispatch"),
            "const useToggle = () => useState(false)\nexport default useToggle" to (ClassStereotype.HOOK to "useToggle"),
            "const useToggle = () => useState(false)\nexport { useToggle }" to (ClassStereotype.HOOK to "useToggle"),
            // An apostrophe in JSX text does not swallow the rest of the file.
            "import { Outlet } from '@tanstack/react-router'\nconst A = () => <p>Don't</p>\n// <Outlet />\nexport const B = () => <Outlet />"
                to (ClassStereotype.LAYOUT to "<Outlet />"),
        )
        for ((source, expected) in cases) {
            val match = ReactStereotypes.analyze(source)
            assertEquals(source, expected, match?.stereotype to match?.evidence)
        }
    }

    fun testLookAlikesHaveNoRole() {
        for (source in listOf(
            "import { createFileRoute } from './router'\nexport const Route = createFileRoute('/orders')({})",
            "import { useForm } from './use-form'\nexport const A = () => useForm()",
            "import { useFormContext } from 'react-hook-form'\nexport const Field = () => useFormContext()",
            "// import { useForm } from 'react-hook-form'\nexport const a = 1",
            // Imported, but not used.
            "import { Outlet } from '@tanstack/react-router'\nexport const a = 1",
            "import { Outlet } from '@tanstack/react-router'\nconst A = () => <p>Don't</p>\n// <Outlet />",
            "import { create } from './factory'\nexport const a = create()",
            "import { createContext } from './context'\nexport const a = createContext()",
            "import type { Store } from '@tanstack/react-store'\nexport type Cart = Store<number>",
            "export { useOrders } from './useOrders'\nexport * from './useCart'",
            "export const user = 1\nexport const used = 2\nfunction useLocal() {}",
            // A component file may define an atom or export a hook beside it.
            "import { atom } from 'jotai'\nconst open = atom(false)\nexport const Menu = () => <nav />",
            "export const useOpen = () => useState(false)\nexport const Menu = () => <nav />",
            // A component that loads its own data is not a hook, and one that uses a button is not a wrapper.
            "import { useQuery } from '@tanstack/react-query'\nexport function Orders() { const q = useQuery({}); return <p /> }",
            "import { Button } from '@acme/ui'\nexport const Save = () => <Button>Save</Button>",
            "import { Button } from '@acme/ui'\nexport const Save = (p) => <div {...p}><Button>Save</Button></div>",
        )) {
            assertNull(source, ReactStereotypes.analyze(source))
        }
    }

    fun testDesignSystemModules() {
        for (module in listOf(
            "@acme/ui", "@repo/ui/button", "@acme/design-system", "@navikt/ds-react", "@digdir/designsystemet-react",
            "@radix-ui/react-dialog", "@base-ui/react", "react-aria-components", "@mui/material/Button", "antd", "@/components/ui/button",
        )) assertTrue(module, ReactStereotypes.isDesignSystem(module))
        for (module in listOf("react", "@tanstack/react-query", "./ui", "../components/Button", "@/features/ui", "~/components/x", "lodash")) {
            assertFalse(module, ReactStereotypes.isDesignSystem(module))
        }
    }

    fun testEndToEndTestsByImportOrFolder() {
        packageJson("web", """{ "devDependencies": { "@playwright/test": "1.60.0", "cypress": "15.0.0" } }""")
        val playwright = "import { expect, test } from '@playwright/test'\ntest('orders', async () => {})"
        assertEquals("Playwright", endToEnd("web/tests/orders.spec.ts", playwright))
        assertEquals("Playwright", endToEnd("web/e2e/cart.spec.ts", "import { test } from './fixtures'\ntest('cart', () => {})"))
        assertEquals("Cypress", endToEnd("web/cypress/e2e/login.cy.ts", "it('logs in', () => {})"))
        assertEquals("Cypress", endToEnd("web/specs/home.cy.ts", "it('opens', () => { cy.visit('/') })"))

        assertNull("Fixtures are not tests", match("web/e2e/fixtures.ts", "import { test } from '@playwright/test'\nexport const t = test('x')"))
        assertNull("Unit tests are not end to end", match("web/src/price.test.ts", "import { test } from 'vitest'\ntest('x', () => {})"))
        assertNull("Cypress component tests mount", match("web/src/Button.cy.tsx", "it('mounts', () => { cy.mount(<Button />) })"))

        packageJson("repo", """{ "devDependencies": { "@playwright/test": "1.60.0" } }""")
        assertEquals("Playwright", endToEnd("repo/apps/web-e2e/src/orders.spec.ts", "import { test } from './fixtures'"))
    }

    fun testTestsAndStoriesHaveNoProductionRole() {
        packageJson("web", """{ "dependencies": { "react": "19.0.0", "react-hook-form": "7.0.0" } }""")
        val form = "import { useForm } from 'react-hook-form'\nexport const OrderForm = () => useForm()"
        assertEquals(ClassStereotype.FORM, match("web/src/OrderForm.tsx", form))
        assertNull(match("web/src/OrderForm.test.tsx", form))
        assertNull(match("web/src/OrderForm.stories.tsx", form))
    }

    fun testSourcesAreReadOnlyInReactPackages() {
        packageJson("tool", """{ "dependencies": { "typescript": "6.0.0" } }""")
        assertNull(match("tool/src/form.ts", "import { useForm } from 'react-hook-form'\nexport const a = useForm()"))
    }

    fun testRoutesAreBadgedEntryPointsAndLayoutsAreNot() {
        packageJson("web", """{ "dependencies": { "react": "19.0.0", "@tanstack/react-router": "1.0.0" } }""")
        val route = file("web/src/routes/orders.tsx", "import { createFileRoute } from '@tanstack/react-router'\nexport const Route = createFileRoute('/orders')({})")
        val layout = file("web/src/routes/__root.tsx", "import { createRootRoute } from '@tanstack/react-router'\nexport const Route = createRootRoute({})")
        assertEquals(ClassStereotype.ROUTE, (IconResolver.resolve(route, project) as? StereotypeBadgeIcon)?.stereotype)
        assertEquals(ClassStereotype.LAYOUT, (IconResolver.resolve(layout, project) as? StereotypeBadgeIcon)?.stereotype)
        assertTrue(EmberkaiScope.ENTRY_POINTS.contains(route, project))
        assertFalse(EmberkaiScope.ENTRY_POINTS.contains(layout, project))
    }

    private fun endToEnd(path: String, content: String): String? =
        NodeStereotypes.match(file(path, content), project)?.takeIf { it.stereotype == ClassStereotype.E2E_TEST }?.evidence

    private fun match(path: String, content: String): ClassStereotype? = NodeStereotypes.match(file(path, content), project)?.stereotype

    private fun packageJson(directory: String, content: String) = file("$directory/package.json", content)

    private fun file(path: String, content: String): VirtualFile = myFixture.addFileToProject(path, content).virtualFile
}
