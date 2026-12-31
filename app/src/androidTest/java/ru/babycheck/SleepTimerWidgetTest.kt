package ru.babycheck

import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SleepTimerWidgetTest {
    private fun measureWidget(root: View, heightDp: Int) {
        val density = root.resources.displayMetrics.density
        val width = (110 * density).toInt()
        val height = (heightDp * density).toInt()
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, width, height)
    }

    @Test fun twoCellSleepWidgetKeepsManualEntryAndTimerVisible() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.runOnMainSync {
            val parent = FrameLayout(context)
            val root = renderSleepWidget(context, null, null, 1000L).apply(context, parent)
            val button = root.findViewById<TextView>(R.id.widget_action)
            val manual = root.findViewById<ImageView>(R.id.widget_manual_sleep)
            val clock = root.findViewById<Chronometer>(R.id.widget_clock)
            val title = root.findViewById<TextView>(R.id.widget_title)
            measureWidget(root, 110)
            assertTrue(manual.hasOnClickListeners())
            assertTrue(button.hasOnClickListeners())
            assertEquals("Начать", button.text.toString())
            assertEquals(View.VISIBLE, title.visibility)
            assertEquals(View.GONE, clock.visibility)
            val sleep = DiaryTimer("sample", SLEEP, 1000L, LEFT)
            renderSleepWidget(context, sleep, null, 2000L).reapply(context, root)
            measureWidget(root, 110)
            assertEquals(View.GONE, title.visibility)
            assertEquals(View.VISIBLE, clock.visibility)
            assertTrue(clock.height > 0)
            assertEquals("Стоп", button.text.toString())
            assertTrue(button.width > 0 && button.right <= manual.left)
            assertTrue(manual.right <= root.width && manual.height > 0)
            renderSleepWidget(context, sleep.copy(kind = BREASTFEEDING), null, 3000L).reapply(context, root)
            assertEquals(View.GONE, clock.visibility)
            assertEquals("Открыть", button.text.toString())
        }
    }

    @Test fun widgetShowsStartClockStopAndFeedingLock() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.runOnMainSync {
            val parent = FrameLayout(context)
            val root = renderSleepTimer(context, null, 1000L).apply(context, parent)
            val button = root.findViewById<TextView>(R.id.widget_action)
            val clock = root.findViewById<Chronometer>(R.id.widget_clock)
            measureWidget(root, 40)
            assertTrue(root.hasOnClickListeners())
            assertTrue(button.height > 0)
            assertEquals("Начать сон", button.text.toString())
            assertEquals(View.GONE, clock.visibility)
            val sleep = DiaryTimer("sample", SLEEP, 1000L, LEFT)
            renderSleepTimer(context, sleep, 2000L).reapply(context, root)
            measureWidget(root, 40)
            assertTrue(clock.height > 0 && button.top >= clock.bottom && button.bottom <= root.height)
            assertEquals("Завершить", button.text.toString())
            assertEquals(View.VISIBLE, clock.visibility)
            renderSleepTimer(context, sleep.copy(kind = BREASTFEEDING), 3000L).reapply(context, root)
            assertEquals("Открыть дневник", button.text.toString())
            assertEquals(View.GONE, clock.visibility)
        }
    }
}
