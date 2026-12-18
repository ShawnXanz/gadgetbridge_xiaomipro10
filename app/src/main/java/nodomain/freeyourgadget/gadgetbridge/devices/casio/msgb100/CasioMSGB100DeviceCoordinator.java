package nodomain.freeyourgadget.gadgetbridge.devices.casio.msgb100;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.devices.casio.gab2100.AbstractCasioGAB2100DeviceCoordinator;

public class CasioMSGB100DeviceCoordinator extends AbstractCasioGAB2100DeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO MSG-B100");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casiomsgb100;
    }
}
