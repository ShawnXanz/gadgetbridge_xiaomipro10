package nodomain.freeyourgadget.gadgetbridge.util.language

import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertTrue
import kotlin.test.fail

class PluralResourcesTest {
    /**
     * Ensure all plurals have the "other" item, which Android uses when the item for the quantity is missing.
     * Without it, getQuantityString throws and Gadgetbridge crashes (#7812).
     */
    @Test
    fun everyPluralHasOtherItem() {
        val resDir = File(System.getProperty("user.dir")!!, "src/main/res")
        val valueFiles = resDir.listFiles { dir -> dir.isDirectory && dir.name.startsWith("values") }
            ?.flatMap { dir -> dir.listFiles { file -> file.extension == "xml" }.orEmpty().toList() }
            .orEmpty()
        assertTrue(valueFiles.isNotEmpty(), "No resource files found in $resDir")

        val documentBuilder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val missing = valueFiles.sorted().flatMap { file ->
            val plurals = documentBuilder.parse(file).getElementsByTagName("plurals")
            (0 until plurals.length)
                .map { plurals.item(it) as Element }
                .filter { plural -> !plural.hasQuantity("other") }
                .map { plural -> "${file.parentFile!!.name}/${file.name}: ${plural.getAttribute("name")}" }
        }

        if (missing.isNotEmpty()) {
            fail("Plurals without \"other\" item:\n" + missing.joinToString("\n"))
        }
    }

    private fun Element.hasQuantity(quantity: String): Boolean {
        val items = getElementsByTagName("item")
        return (0 until items.length).any {
            (items.item(it) as Element).getAttribute("quantity") == quantity
        }
    }
}
