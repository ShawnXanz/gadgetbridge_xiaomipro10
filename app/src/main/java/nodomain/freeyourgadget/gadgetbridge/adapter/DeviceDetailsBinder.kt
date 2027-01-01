package nodomain.freeyourgadget.gadgetbridge.adapter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails

/** Shows the details of a device on its card, one row for each, with the name on the left and the value on the right. */
object DeviceDetailsBinder {
    /**
     * The details that identify a device, in the order in which they are shown. They come last, after everything that
     * can change. The keys are the names that [GBDevice] and the device supports use.
     */
    private val IDENTITY_LABELS: Map<String, Int> = linkedMapOf(
        "FW" to R.string.kind_firmware,
        "FW2" to R.string.device_card_detail_firmware_2,
        "HW" to R.string.device_card_detail_hardware,
        "SERIAL" to R.string.device_card_detail_serial,
        "ADDR" to R.string.address,
        "ADDR2" to R.string.device_card_detail_address_2,
    )

    @JvmStatic
    fun bind(container: LinearLayout, device: GBDevice, context: Context) {
        container.removeAllViews()

        val identityKeys = IDENTITY_LABELS.keys.toList()
        // The sort is stable. All other details have the index -1 and keep their order.
        val details = device.deviceInfos.sortedBy { identityKeys.indexOf(it.key()) }

        val inflater = LayoutInflater.from(context)
        for (detail in details) {
            val key = detail.key()
            @StringRes val label = IDENTITY_LABELS[key]
            val name = if (label != null) context.getString(label) else key
            val value = detail.details.orEmpty()

            val row = inflater.inflate(R.layout.device_card_detail, container, false)
            row.findViewById<TextView>(R.id.device_card_detail_name).text = name
            row.findViewById<TextView>(R.id.device_card_detail_value).text = value
            if (value.isNotEmpty()) {
                row.setOnClickListener { copy(context, name, value) }
            }
            container.addView(row)
        }
    }

    /** The names end with a colon and a space, from the time when name and value were one text. */
    private fun ItemWithDetails.key(): String = name.orEmpty().trim().removeSuffix(":")

    private fun copy(context: Context, name: String, value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(name, value))
        Toast.makeText(context, R.string.copied_to_clipboard, Toast.LENGTH_SHORT).show()
    }
}
