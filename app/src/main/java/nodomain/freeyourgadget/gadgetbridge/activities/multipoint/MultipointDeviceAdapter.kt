package nodomain.freeyourgadget.gadgetbridge.activities.multipoint

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.recyclerview.widget.RecyclerView
import nodomain.freeyourgadget.gadgetbridge.R

class MultipointDeviceAdapter(
    private val devices: List<MultipointDevice>,
    private val onAction: (MultipointDevice, Action) -> Unit
) : RecyclerView.Adapter<MultipointDeviceAdapter.DeviceViewHolder>() {

    var allowAction = false

    enum class Action {
        CONNECT,
        DISCONNECT,
        FORGET,
    }

    class DeviceViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val deviceIcon: ImageView = itemView.findViewById(R.id.device_icon)
        val deviceName: TextView = itemView.findViewById(R.id.device_name)
        val deviceAddress: TextView = itemView.findViewById(R.id.device_address)
        val connectionButton: Button = itemView.findViewById(R.id.connection_button)
        val forgetButton: Button = itemView.findViewById(R.id.forget_button)

        val connectedIconContext = ContextThemeWrapper(
            itemView.context,
            R.style.ThemeOverlay_App_DeviceCardIcon_Connected,
        )
        val disconnectedIconContext = ContextThemeWrapper(
            itemView.context,
            R.style.ThemeOverlay_App_DeviceCardIcon,
        )
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_multipoint_device, parent, false)
        return DeviceViewHolder(view)
    }

    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) {
        val device = devices[position]
        val context = holder.itemView.context

        holder.deviceName.text = device.name ?: context.getString(R.string.unknown)
        holder.deviceAddress.text = if (device.isActive) {
            context.getString(R.string.bluetooth_multipoint_active_device, device.address)
        } else {
            device.address
        }

        val (iconContext, buttonText, action) = if (device.isConnected) {
            Triple(
                holder.connectedIconContext,
                context.getString(R.string.controlcenter_disconnect),
                Action.DISCONNECT
            )
        } else {
            Triple(
                holder.disconnectedIconContext,
                context.getString(R.string.connect),
                Action.CONNECT
            )
        }

        val allowConnect = allowAction && devices.count { it.isConnected } < 2
        val allowDisconnect = allowAction

        holder.deviceIcon.setImageDrawable(
            AppCompatResources.getDrawable(iconContext, R.drawable.ic_multipoint_device)
        )
        holder.deviceIcon.setBackground(
            AppCompatResources.getDrawable(iconContext, R.drawable.device_card_icon_bg)
        )
        holder.connectionButton.text = buttonText
        holder.connectionButton.isEnabled = when (action) {
            Action.CONNECT -> allowConnect
            Action.DISCONNECT -> allowDisconnect
            Action.FORGET -> false
        }
        holder.connectionButton.setOnClickListener {
            onAction(device, action)
        }
        holder.forgetButton.visibility = if (device.canForget) View.VISIBLE else View.GONE
        holder.forgetButton.isEnabled = allowAction
        holder.forgetButton.setOnClickListener {
            onAction(device, Action.FORGET)
        }
    }

    override fun getItemCount(): Int = devices.size
}
