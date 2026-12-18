package nodomain.freeyourgadget.gadgetbridge.devices.casio.gprb1000;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;

public class CasioGPRB1000DeviceCoordinator extends AbstractCasioGPRB1000DeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO GPR-B1000");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casiogprb1000;
    }
}
