package nodomain.freeyourgadget.gadgetbridge.devices.casio.gab2100;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.devices.casio.gwb5600.CasioGWB5600DeviceCoordinator;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

public abstract class AbstractCasioGAB2100DeviceCoordinator extends CasioGWB5600DeviceCoordinator {
    @Override
    public int getClockCount() {
        return 2;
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
}
