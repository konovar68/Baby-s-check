package ru.babycheck

internal enum class DiaryBackAction { TODAY, SHOW_HINT, MINIMIZE }

internal class DiaryBackNavigation {
    private var lastPressAt: Long? = null

    fun press(onToday: Boolean, now: Long): DiaryBackAction {
        val previous = lastPressAt
        if (onToday && previous != null && now - previous in 0..2_000L) {
            reset()
            return DiaryBackAction.MINIMIZE
        }
        lastPressAt = now
        return if (onToday) DiaryBackAction.SHOW_HINT else DiaryBackAction.TODAY
    }

    fun reset() {
        lastPressAt = null
    }
}
