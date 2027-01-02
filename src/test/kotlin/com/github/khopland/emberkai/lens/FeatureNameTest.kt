package com.github.khopland.emberkai.lens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class FeatureNameTest {
    @Test
    fun namesSplitIntoWords() {
        assertEquals(listOf("create", "order", "request"), FeatureName.words("CreateOrderRequest"))
        assertEquals(listOf("order", "dtos"), FeatureName.words("OrderDTOs"))
        assertEquals(listOf("url", "shortener"), FeatureName.words("URLShortener"))
        assertEquals(listOf("v", "12", "add", "order", "lines"), FeatureName.words("V12__add_order_lines"))
        assertEquals(listOf("søknad", "controller"), FeatureName.words("SøknadController"))
    }

    @Test
    fun singularAndPluralAreTheSameFeature() {
        for ((one, many) in mapOf(
            "order" to "orders", "category" to "categories", "case" to "cases", "status" to "statuses", "address" to "addresses",
            "box" to "boxes", "invoice" to "invoices", "movie" to "movies",
        )) {
            assertEquals(FeatureName.of(listOf(one)), FeatureName.of(listOf(many)))
        }
        assertNotEquals(FeatureName.of(listOf("order")), FeatureName.of(listOf("border")))
    }

    @Test
    fun aFeatureLeadsItsNamesAfterAnyAction() {
        val orders = FeatureName.of(listOf("orders"))!!
        for (name in listOf("OrderController", "CreateOrderRequest", "useUpdateOrderStatus", "order_lines", "AdminOrderApi", "orders")) {
            assertTrue(name, orders.leads(FeatureName.words(name)))
        }
        // A purchase order is another feature, and so is what merely mentions an order.
        for (name in listOf("PurchaseOrderController", "CustomerOrders", "create", "Controller")) {
            assertFalse(name, orders.leads(FeatureName.words(name)))
        }
        assertTrue(FeatureName.of(listOf("search"))!!.leads(FeatureName.words("SearchController")))
        assertTrue(FeatureName.of(listOf("purchase", "order"))!!.leads(FeatureName.words("PurchaseOrdersTable")))
    }

    @Test
    fun theFeatureIsWhatIsLeftOfAFileName() {
        for ((name, feature) in mapOf<String, String?>(
            "OrderController" to "order", "CreateOrderRequest" to "order", "useOrders" to "orders", "test_orders" to "orders", "ordersSlice" to "orders", "withOrderAccess" to "order access",
            "StoreController" to null, "OrderListPage" to "order",
            "PurchaseOrderDto" to "purchase order", "SearchController" to "search",
        )) {
            assertEquals(name, feature, FeatureName.within(FeatureName.words(name))?.label)
        }
        assertNull(FeatureName.within(FeatureName.words("EditButton")))
        assertNull(FeatureName.within(FeatureName.words("index")))
        assertEquals("store", FeatureName.withinLoosely(FeatureName.words("StoreController"))?.label)
        assertEquals("card", FeatureName.withinLoosely(FeatureName.words("CardController"))?.label)
        assertNull(FeatureName.withinLoosely(FeatureName.words("Controller")))
    }
}
