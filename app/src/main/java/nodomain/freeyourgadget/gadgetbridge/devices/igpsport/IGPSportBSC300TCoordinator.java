package nodomain.freeyourgadget.gadgetbridge.devices.igpsport;

import androidx.annotation.NonNull;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

public class IGPSportBSC300TCoordinator extends IGPSportAbstractCoordinator {

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_igpsport_bsc300t;
    }

    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("BSC300T");
    }

    @Override
    public boolean supportsWeather(@NonNull final GBDevice device) {
        return true;
    }
}
