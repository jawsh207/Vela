/** Checks that a widget waiting for its setup screen is read back the same after Vela is restarted. */
package app.vela.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingWidgetTest {

    @Test
    fun itComesBackTheSame() {
        listOf(
            WidgetTarget.Feed,
            WidgetTarget.Home,
            WidgetTarget.Cell(page = 2, col = 1, row = 3),
            WidgetTarget.Placeholder("an-item"),
        ).forEach { target ->
            PendingWidget.Step.entries.forEach { step ->
                val widget = PendingWidget(step, 42, "app.example/.Clock", target)
                assertEquals(widget, PendingWidget.decode(widget.encode()))
            }
        }
    }

    @Test
    fun anythingElseIsNoWidget() {
        assertNull(PendingWidget.decode(""))
        assertNull(PendingWidget.decode("BIND\n1\np/w\nmoon"))
        assertNull(PendingWidget.decode("BIND\n1\np/w\ncell\n0"))
    }
}
