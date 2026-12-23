package nodomain.freeyourgadget.gadgetbridge.devices.sbm_67

import nodomain.freeyourgadget.gadgetbridge.R
import java.util.regex.Pattern

class SensiplastSBM70Coordinator : AbstractSBM67Coordinator() {
    override fun getSupportedDeviceName(): Pattern = Pattern.compile("^SBM70$")

    override fun getManufacturer(): String = "Sensiplast"

    override fun getDeviceNameResource(): Int = R.string.devicetype_sensiplast_sbm_70

    override fun getBondingStyle(): Int = BONDING_STYLE_BOND
}
