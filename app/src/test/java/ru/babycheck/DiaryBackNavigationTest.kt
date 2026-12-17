package ru.babycheck

import org.junit.Assert.assertEquals
import org.junit.Test

class DiaryBackNavigationTest {
    private val navigation = DiaryBackNavigation()

    @Test fun backsFromSectionToTodayAndThenMinimizesWithinTwoSeconds() {
        assertEquals(DiaryBackAction.TODAY, navigation.press(onToday = false, now = 100L))
        assertEquals(DiaryBackAction.MINIMIZE, navigation.press(onToday = true, now = 2_100L))
        assertEquals(DiaryBackAction.SHOW_HINT, navigation.press(onToday = true, now = 2_200L))
    }

    @Test fun expiredPressFromTodayStartsANewWindow() {
        assertEquals(DiaryBackAction.SHOW_HINT, navigation.press(onToday = true, now = 100L))
        assertEquals(DiaryBackAction.SHOW_HINT, navigation.press(onToday = true, now = 2_101L))
        assertEquals(DiaryBackAction.MINIMIZE, navigation.press(onToday = true, now = 2_200L))
    }

    @Test fun openingAnOverlayCancelsThePendingPress() {
        navigation.press(onToday = true, now = 100L)
        navigation.reset()
        assertEquals(DiaryBackAction.SHOW_HINT, navigation.press(onToday = true, now = 200L))
    }
}
