package com.github.khopland.emberkai.lens

import com.github.khopland.emberkai.IconProviderTestCase
import com.intellij.openapi.actionSystem.ActionUiKind
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.impl.SimpleDataContext
import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.PsiTestUtil

internal class VerticalSliceLensTest : IconProviderTestCase() {
    private val orders = VerticalSliceLens(FeatureName.of(listOf("orders"))!!)

    override fun tearDown() {
        try {
            IconLensService.getIfCreated(project)?.select(null)
            for (root in listOf(JAVA, TEST)) myFixture.findFileInTempDir(root)?.let { PsiTestUtil.removeSourceRoot(module, it) }
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    fun testSliceKeepsOneFeatureAcrossTheMonorepo() {
        val members = mapOf(
            "$JAVA/com/acme/web/OrderController.java" to controller("OrderController"),
            "$JAVA/com/acme/web/dto/OrderDto.java" to "package com.acme.web.dto; public record OrderDto(long id) {}",
            "$JAVA/com/acme/web/dto/CreateOrderRequest.java" to "package com.acme.web.dto; public record CreateOrderRequest() {}",
            "$MIGRATIONS/V1__init.sql" to "create table customers (id int);\ncreate table if not exists shop.orders (id int);",
            "$MIGRATIONS/V3__status.sql" to "alter table order_lines add column status text;",
            "$MIGRATIONS/V5__seed_orders.sql" to "select load_fixtures();",
            "$WEB/routes/_app.orders.\$orderId.tsx" to route("/orders/\$orderId"),
            "$WEB/routes/customers.orders.tsx" to route("/customers/orders"),
            "$WEB/features/orders/StatusBadge.tsx" to "export const StatusBadge = () => <b />",
            "$WEB/features/orders/queries.ts" to "import { queryOptions } from '@tanstack/react-query'\nexport const all = () => queryOptions({})",
            "$WEB/hooks/useCreateOrder.ts" to "import { useMutation } from '@tanstack/react-query'\nexport const useCreateOrder = () => useMutation({})",
            "$WEB/components/OrderForm.tsx" to "export const OrderForm = () => <form />",
            "$JAVA/com/acme/OrderService.java" to "package com.acme; public interface OrderService {}",
            "$JAVA/com/acme/OrderServiceImpl.java" to "package com.acme; class OrderServiceImpl implements OrderService {}",
            // By annotation, in a name that says nothing of its layer.
            "$JAVA/com/acme/OrderPricing.java" to "package com.acme; @org.springframework.stereotype.Service public class OrderPricing {}",
            "$JAVA/com/acme/Order.java" to "package com.acme; import jakarta.persistence.Entity; @Entity public class Order {}",
            "$JAVA/com/acme/OrderRepository.java" to "package com.acme; public interface OrderRepository {}",
            "$TEST/com/acme/OrderServiceTest.java" to "package com.acme; class OrderServiceTest {}",
            "$TEST/com/acme/OrderFixtures.java" to "package com.acme; class OrderFixtures {}",
            "$WEB/features/orders/OrderForm.test.tsx" to "test('x', () => {})",
            "$WEB/features/orders/__tests__/format.ts" to "test('x', () => {})",
            "apps/web/e2e/orders.spec.ts" to "import { test } from './fixtures'",
            // The rest of a React feature, by name or in its folder.
            "$WEB/features/orders/format.ts" to "export const format = (n) => n",
            "$WEB/features/orders/OrderForm.stories.tsx" to "export default {}",
            "$WEB/features/orders/OrderForm.module.css" to "",
            "$WEB/stores/orderStore.ts" to "export const useOrderStore = create(() => ({}))",
            "$WEB/stores/ordersSlice.ts" to "",
            "$WEB/context/OrderContext.tsx" to "",
            "$WEB/hooks/useOrderTotals.ts" to "export const useOrderTotals = () => 1",
            "$WEB/api/orders.ts" to "",
            "$WEB/lib/withOrderAccess.ts" to "",
            "$WEB/graphql/GetOrders.graphql" to "",
            // Contracts in packages without React, shared with the back end.
            "packages/contracts/src/order.schema.ts" to "",
            "packages/contracts/src/types/order.ts" to "",
            "$JAVA/com/acme/OrderPaidListener.java" to
                "package com.acme; import org.springframework.kafka.annotation.KafkaListener; public class OrderPaidListener { @KafkaListener void on() {} }",
            "services/jobs/order_service.py" to "",
            "services/jobs/test_orders.py" to "",
        )
        val others = mapOf(
            "$JAVA/com/acme/web/CustomerController.java" to controller("CustomerController"),
            "$JAVA/com/acme/web/PurchaseOrderController.java" to controller("PurchaseOrderController"),
            // Named for the feature, but none of the slice's kinds of file.
            "$JAVA/com/acme/OrderHelper.java" to "package com.acme; public class OrderHelper {}",
            "$MIGRATIONS/V2__customers.sql" to "-- like orders\nalter table customers add constraint fk foreign key (o) references orders (id) on update cascade;",
            "$MIGRATIONS/V4__purchase_orders.sql" to "create table purchase_orders (id int);",
            "$WEB/routes/customers.tsx" to route("/customers"),
            "$WEB/stores/customerStore.ts" to "",
            "$WEB/lib/format.ts" to "",
            "$WEB/styles/theme.css" to "",
            // A Node service keeps its helpers out, as the JVM ones do.
            "packages/contracts/src/orderMapper.ts" to "",
            "docs/orders.css" to "",
            "$JAVA/com/acme/CustomerService.java" to "package com.acme; public class CustomerService {}",
            "$TEST/com/acme/CustomerServiceTest.java" to "package com.acme; class CustomerServiceTest {}",
            "$WEB/features/customers/CustomerTable.tsx" to "export const CustomerTable = () => <table />",
            "docs/orders.md" to "# Orders",
        )
        monorepo(members + others)

        val snapshot = runReadAction { LensSnapshot.collect(project, orders) }

        for (path in members.keys) assertTrue(path, snapshot.highlights(file(path)))
        for (path in others.keys) assertFalse(path, snapshot.highlights(file(path)))
        assertEquals(members.size, snapshot.memberCount)
        assertTrue("Folders that lead to a member stay lit", snapshot.highlights(file("$WEB/features/orders")))
        assertFalse(snapshot.highlights(file("$WEB/features/customers")))
    }

    fun testSelectionNamesTheFeature() {
        monorepo(
            mapOf(
                "$JAVA/com/acme/web/OrderController.java" to controller("OrderController"),
                "$MIGRATIONS/V1__init.sql" to "create table orders (id int);",
                "$WEB/routes/orders/\$orderId/index.tsx" to route("/orders/\$orderId"),
                "$WEB/routes/_app.orders.index.tsx" to route("/orders"),
                "$WEB/features/orders/components/StatusBadge.tsx" to "",
                "$WEB/hooks/useOrders.ts" to "",
                "$WEB/stores/orderStore.ts" to "",
                "$WEB/main.tsx" to "",
                "docs/guide.md" to "",
            ),
        )
        for (path in listOf(
            "$JAVA/com/acme/web/OrderController.java", "$MIGRATIONS/V1__init.sql", "$WEB/routes/orders/\$orderId/index.tsx",
            "$WEB/routes/_app.orders.index.tsx", "$WEB/features/orders/components/StatusBadge.tsx", "$WEB/features/orders/components",
            "$WEB/hooks/useOrders.ts", "$WEB/stores/orderStore.ts",
        )) {
            assertEquals(path, orders, selection(path))
        }
        assertNull(selection("$WEB/main.tsx")?.displayName)
        assertNull(selection("docs/guide.md")?.displayName)
        assertNull(selection("docs")?.displayName)
        assertEquals("Vertical slice: order", selection("$JAVA/com/acme/web/OrderController.java")?.displayName)
    }

    fun testMenuOffersTheSelectedFeatureAndTheActiveSlice() {
        monorepo(mapOf("$WEB/hooks/useOrders.ts" to "", "$WEB/hooks/useCustomers.ts" to ""))
        assertEquals(listOf("Vertical slice: orders"), menu("$WEB/hooks/useOrders.ts"))

        PlatformTestUtil.waitForPromise(IconLensService.getInstance(project).select(orders)!!)
        assertEquals("one entry when they are the same", listOf("Vertical slice: orders"), menu("$WEB/hooks/useOrders.ts"))
        assertEquals(listOf("Vertical slice: orders", "Vertical slice: customers"), menu("$WEB/hooks/useCustomers.ts"))
    }

    fun testMigrationTables() {
        assertEquals(listOf("orders"), MigrationTables.parse("CREATE TABLE IF NOT EXISTS \"shop\".\"orders\" (id int)"))
        assertEquals(listOf("orders"), MigrationTables.parse("create unique index concurrently ix on shop.orders (id);"))
        assertEquals(listOf("orders", "lines"), MigrationTables.parse("insert into orders values (1); update lines set a = 1;"))
        assertEquals(emptyList<String>(), MigrationTables.parse("/* drop table orders */ -- alter table orders\nselect 1"))
        assertEquals(listOf("orders"), MigrationTables.parse("""<addForeignKeyConstraint baseTableName="orders" referencedTableName="customers"/>"""))
        assertEquals(listOf("orders"), MigrationTables.parse("- createTable:\n    tableName: orders"))
        assertEquals(listOf("orders"), MigrationTables.parse("""{ "createTable": { "tableName": "orders" } }"""))
    }

    private fun menu(path: String): List<String?> {
        val context = SimpleDataContext.builder()
            .add(CommonDataKeys.PROJECT, project)
            .add(CommonDataKeys.VIRTUAL_FILE, file(path))
            .build()
        val event = AnActionEvent.createEvent(context, null, "test", ActionUiKind.NONE, null)
        return IconLensActionGroup().getChildren(event).map { it.templatePresentation.text }.filter { it.orEmpty().startsWith("Vertical slice") }
    }

    private fun selection(path: String): VerticalSliceLens? = runReadAction { VerticalSliceLens.forSelection(file(path), project) }

    private fun monorepo(files: Map<String, String>) {
        // The Java source root has to exist before its classes, so their annotations are indexed.
        PsiTestUtil.addSourceRoot(module, myFixture.tempDirFixture.findOrCreateDir(JAVA))
        PsiTestUtil.addSourceRoot(module, myFixture.tempDirFixture.findOrCreateDir(TEST), true)
        myFixture.addFileToProject(
            "apps/web/package.json",
            """{ "dependencies": { "react": "19.0.0", "@tanstack/react-router": "1.0.0", "@tanstack/react-query": "5.0.0" } }""",
        )
        myFixture.addFileToProject("packages/contracts/package.json", """{ "dependencies": { "zod": "4.0.0" } }""")
        files.forEach { (path, content) -> myFixture.addFileToProject(path, content) }
    }

    private fun file(path: String): VirtualFile =
        myFixture.tempDirFixture.findOrCreateDir("").let { root -> VfsUtilCore.findRelativeFile(path, root) } ?: error("No $path")

    private fun controller(name: String) =
        "package com.acme.web;\nimport org.springframework.web.bind.annotation.RestController;\n@RestController\npublic class $name {}"

    private fun route(path: String) =
        "import { createFileRoute } from '@tanstack/react-router'\nexport const Route = createFileRoute('$path')({})"

    private companion object {
        const val JAVA = "services/shop/src/main/java"
        const val TEST = "services/shop/src/test/java"
        const val MIGRATIONS = "services/shop/src/main/resources/db/migration"
        const val WEB = "apps/web/src"
    }
}
