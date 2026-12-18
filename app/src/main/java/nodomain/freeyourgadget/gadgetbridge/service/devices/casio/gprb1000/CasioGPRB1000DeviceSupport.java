package nodomain.freeyourgadget.gadgetbridge.service.devices.casio.gprb1000;

import nodomain.freeyourgadget.gadgetbridge.service.devices.casio.gwb5600.CasioGWB5600DeviceSupport;

public class CasioGPRB1000DeviceSupport extends CasioGWB5600DeviceSupport {
    @Override
    public DevicePreference[] supportedDevicePreferences() {
        // same as parent, without LanguagePreference
        return new DevicePreference[] {
            new TimeFormatPreference(),
            new DayMonthOrderPreference(),
            new OperatingSoundPreference(),
            new HourlyChimePreference(),
            new AutoLightPreference(),
            new LongerLightDurationPreference(),
            new PowerSavingPreference(),
            new ConnectionDurationPreference(),
            new TimeSyncPreference(),
        };
    }
}
