package nodomain.freeyourgadget.gadgetbridge.devices.casio.gstb100;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.devices.casio.gab2100.AbstractCasioGAB2100DeviceCoordinator;

public class CasioGSTB1000DeviceCoordinator extends AbstractCasioGAB2100DeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO GST-B1000");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casiogstb1000;
    }
}
