package nodomain.freeyourgadget.gadgetbridge.devices.casio.ecbs100;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;

public class CasioECB20DeviceCoordinator extends AbstractCasioECBDeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO ECB-20");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casioecb20;
    }
}
