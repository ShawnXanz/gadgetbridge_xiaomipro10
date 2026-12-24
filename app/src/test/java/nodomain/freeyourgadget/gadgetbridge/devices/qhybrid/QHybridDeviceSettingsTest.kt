package nodomain.freeyourgadget.gadgetbridge.devices.qhybrid

import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.dsl.ListEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QHybridDeviceSettingsTest {
    private val stock = hybridHRButtonFunctions(emptyList(), "")

    @Test
    fun testAllStockFunctionsWhileInstalledAppsAreUnknown() {
        assertEquals(12, stock.size)
        assertEquals("", stock.first().value)
        assertTrue(stock.all { it is ListEntry.Res })
    }

    @Test
    fun testOnlyInstalledAppsAreListed() {
        val installed = listOf("timerApp", "musicApp", "someWatchface", "otherApp", "customApp")
        val functions = hybridHRButtonFunctions(installed, "musicApp")
        assertEquals(
            listOf("", "musicApp", "timerApp", "workoutApp", "customApp", "otherApp"),
            functions.map { it.value }
        )
        assertEquals(ListEntry.Text("customApp", "customApp"), functions[4])
    }

    @Test
    fun testCurrentValueIsKeptWhenNotInstalled() {
        val functions = hybridHRButtonFunctions(listOf("musicApp"), "weatherApp")
        assertEquals(listOf("", "weatherApp", "musicApp", "workoutApp"), functions.map { it.value })
        assertTrue(functions[1] is ListEntry.Res)
        assertEquals("customApp", hybridHRButtonFunctions(listOf("musicApp"), "customApp").last().value)
    }

    @Test
    fun testCurrentValueIsKeptWhileInstalledAppsAreUnknown() {
        assertEquals(stock + ListEntry.Text("customApp", "customApp"), hybridHRButtonFunctions(emptyList(), "customApp"))
        assertEquals(1, hybridHRButtonFunctions(listOf("customApp"), "customApp").count { it.value == "customApp" })
    }
}
