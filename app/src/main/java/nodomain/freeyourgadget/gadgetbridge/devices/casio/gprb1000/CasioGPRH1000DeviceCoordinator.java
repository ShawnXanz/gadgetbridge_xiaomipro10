package nodomain.freeyourgadget.gadgetbridge.devices.casio.gprb1000;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;

public class CasioGPRH1000DeviceCoordinator extends AbstractCasioGPRB1000DeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO GPR-H1000");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casiogprh1000;
    }
}
