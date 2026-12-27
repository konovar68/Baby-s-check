package ru.babycheck

import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SleepTimerWidgetTest {
    @Test fun widgetShowsStartClockStopAndFeedingLock() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.runOnMainSync {
            val parent = FrameLayout(context)
            val root = renderSleepTimer(context, null, 1000L).apply(context, parent)
            val button = root.findViewById<TextView>(R.id.widget_action)
            val clock = root.findViewById<Chronometer>(R.id.widget_clock)
            assertEquals("Начать сон", button.text.toString())
            assertEquals(View.GONE, clock.visibility)
            val sleep = DiaryTimer("sample", SLEEP, 1000L, LEFT)
            renderSleepTimer(context, sleep, 2000L).reapply(context, root)
            assertEquals("Завершить", button.text.toString())
            assertEquals(View.VISIBLE, clock.visibility)
            renderSleepTimer(context, sleep.copy(kind = BREASTFEEDING), 3000L).reapply(context, root)
            assertEquals("Открыть дневник", button.text.toString())
            assertEquals(View.GONE, clock.visibility)
        }
    }
}
