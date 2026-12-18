package nodomain.freeyourgadget.gadgetbridge.devices.casio.ecbs100;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

public abstract class AbstractCasioECBDeviceCoordinator extends CasioECBS100DeviceCoordinator {
    @Override
    public int getClockCount() {
        return 2;
    }

    @Override
    public int[] getSupportedDeviceSpecificSettings(final GBDevice device) {
        // same as parent, without devicesettings_power_saving
        return new int[]{
                R.xml.devicesettings_timeformat,
                R.xml.devicesettings_dateformat_day_month_order,
                R.xml.devicesettings_operating_sounds,
                R.xml.devicesettings_hourly_chime_enable,
                R.xml.devicesettings_autolight,
                R.xml.devicesettings_light_duration_longer,
                R.xml.devicesettings_casio_connection_duration,
                R.xml.devicesettings_time_sync,
        };
    }
}
