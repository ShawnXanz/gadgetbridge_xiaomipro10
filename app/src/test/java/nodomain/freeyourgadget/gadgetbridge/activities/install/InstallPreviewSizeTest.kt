package nodomain.freeyourgadget.gadgetbridge.activities.install

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ListView
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.adapter.ItemWithDetailsAdapter
import nodomain.freeyourgadget.gadgetbridge.model.GenericItem
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Checks the size of the previews on the install screen, on a display where 160dp are 480 pixels.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w448dp-h997dp-xxhdpi")
class InstallPreviewSizeTest : TestBase() {
    @Test
    fun smallItemPreviewIsEnlarged() {
        val preview = layoutScreen(itemPreview = bitmap(234, 234)).findViewById<ImageView>(R.id.item_preview)

        assertEquals(480, preview.width)
        assertEquals(480, preview.height)
        assertEquals(480f, preview.drawnHeight(), 1f)
    }

    @Test
    fun tallItemPreviewKeepsAspectRatio() {
        val preview = layoutScreen(itemPreview = bitmap(122, 310)).findViewById<ImageView>(R.id.item_preview)

        assertEquals(480f, preview.drawnHeight(), 1f)
        assertEquals(480f * 122 / 310, preview.drawnWidth(), 1f)
    }

    @Test
    fun largeItemPreviewIsNotReduced() {
        val preview = layoutScreen(itemPreview = bitmap(600, 700)).findViewById<ImageView>(R.id.item_preview)

        assertEquals(600f, preview.drawnWidth(), 1f)
        assertEquals(700f, preview.drawnHeight(), 1f)
    }

    @Test
    fun itemWithoutPreviewTakesNoSpace() {
        val preview = layoutScreen().findViewById<ImageView>(R.id.item_preview)

        assertEquals(0, preview.height)
    }

    @Test
    fun smallScreenPreviewIsEnlarged() {
        val preview = layoutScreen(screenPreview = bitmap(234, 234)).findViewById<ImageView>(R.id.previewImage)

        assertEquals(480f, preview.drawnHeight(), 1f)
    }

    private fun layoutScreen(itemPreview: Bitmap? = null, screenPreview: Bitmap? = null): View {
        val context = ContextThemeWrapper(app, R.style.GadgetbridgeTheme)
        val screen = LayoutInflater.from(context).inflate(R.layout.activity_appinstaller, FrameLayout(context), false)

        screen.findViewById<ListView>(R.id.itemListView).adapter = ItemWithDetailsAdapter(
            context,
            listOf(GenericItem("Watchface", "Name").apply {
                icon = R.drawable.ic_watchface
                preview = itemPreview
            })
        )
        if (screenPreview != null) {
            screen.findViewById<ImageView>(R.id.previewImage).apply {
                setImageBitmap(screenPreview)
                visibility = View.VISIBLE
            }
        }

        screen.measure(
            View.MeasureSpec.makeMeasureSpec(1344, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2992, View.MeasureSpec.EXACTLY),
        )
        screen.layout(0, 0, 1344, 2992)
        screen.draw(Canvas(Bitmap.createBitmap(1344, 2992, Bitmap.Config.ARGB_8888)))
        return screen
    }

    private fun bitmap(width: Int, height: Int): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    private fun ImageView.drawnWidth() = drawable.intrinsicWidth * scale(Matrix.MSCALE_X)

    private fun ImageView.drawnHeight() = drawable.intrinsicHeight * scale(Matrix.MSCALE_Y)

    private fun ImageView.scale(index: Int) = FloatArray(9).also { imageMatrix.getValues(it) }[index]
}
