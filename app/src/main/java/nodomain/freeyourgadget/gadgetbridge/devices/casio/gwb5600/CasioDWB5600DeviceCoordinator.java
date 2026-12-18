package nodomain.freeyourgadget.gadgetbridge.devices.casio.gwb5600;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

public class CasioDWB5600DeviceCoordinator extends CasioGWB5600DeviceCoordinator {
    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("CASIO DW-B5600");
    }

    @Override
    public boolean isExperimental() {
        // untested
        return true;
    }

    @Override
    public int[] getSupportedDeviceSpecificSettings(final GBDevice device) {
        // Same as parent, without devicesettings_autolight
        return new int[]{
                R.xml.devicesettings_timeformat,
                R.xml.devicesettings_dateformat_day_month_order,
                R.xml.devicesettings_operating_sounds,
                R.xml.devicesettings_hourly_chime_enable,
                R.xml.devicesettings_light_duration_longer,
                R.xml.devicesettings_power_saving,
                R.xml.devicesettings_casio_connection_duration,
                R.xml.devicesettings_time_sync,
        };
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_casiodwb5600;
    }
}
