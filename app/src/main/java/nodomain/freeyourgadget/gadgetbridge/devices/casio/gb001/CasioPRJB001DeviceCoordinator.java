package nodomain.freeyourgadget.gadgetbridge.devices.casio.gb001;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;

public class CasioPRJB001DeviceCoordinator extends AbstractCasioGB001DeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO PRJ-B001");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casioprjb001;
    }
}
