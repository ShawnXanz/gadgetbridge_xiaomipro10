package nodomain.freeyourgadget.gadgetbridge.service

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.hardware.usb.UsbAccessory

import androidx.annotation.NonNull
import androidx.annotation.Nullable

import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice

abstract class AbstractBluetoothDeviceSupport : AbstractDeviceSupport() {
    private var btAdapter: BluetoothAdapter? = null

    override fun setContext(@NonNull gbDevice: GBDevice, @Nullable btAdapter: BluetoothAdapter?, @NonNull context: Context) {
        super.setContext(gbDevice, btAdapter, context)
        this.btAdapter = btAdapter
    }

    override fun setContext(@NonNull gbDevice: GBDevice, @NonNull usbAccessory: UsbAccessory, @NonNull context: Context) {
        throw IllegalStateException("This is a Bluetooth support class")
    }

    open val bluetoothAdapter: BluetoothAdapter?
        get() = btAdapter
}
