package com.mono.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteOrderTest {
    private fun key(name: String) = AppKey(name, "Main", 0)
    private fun keys(names: String) = names.map { key(it.toString()) }

    @Test fun plainReorder() = assertEquals(keys("cab"), mergeFavoriteOrder(keys("abc"), keys("cab")))

    @Test fun favoritesHiddenByFocusKeepTheirSlots() =
        assertEquals(keys("dbca"), mergeFavoriteOrder(keys("abcd"), keys("dca")))

    @Test fun ignoresAppsThatAreNoLongerFavorites() =
        assertEquals(keys("ba"), mergeFavoriteOrder(keys("ab"), keys("bxa")))
}
