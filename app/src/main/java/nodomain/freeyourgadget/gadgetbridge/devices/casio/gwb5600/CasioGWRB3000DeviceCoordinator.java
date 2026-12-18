package nodomain.freeyourgadget.gadgetbridge.devices.casio.gwb5600;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;

public class CasioGWRB3000DeviceCoordinator extends CasioGWB5600DeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO GWR-B3000");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casiogwrb3000;
    }
}
