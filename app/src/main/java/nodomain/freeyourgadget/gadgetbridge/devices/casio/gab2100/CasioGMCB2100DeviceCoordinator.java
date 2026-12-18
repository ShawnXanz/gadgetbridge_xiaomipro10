package nodomain.freeyourgadget.gadgetbridge.devices.casio.gab2100;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;

public class CasioGMCB2100DeviceCoordinator extends AbstractCasioGAB2100DeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO GMC-B2100");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casiogmcb2100;
    }
}
