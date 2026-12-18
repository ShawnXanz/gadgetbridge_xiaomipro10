package nodomain.freeyourgadget.gadgetbridge.devices.casio.gprb1000;

import androidx.annotation.NonNull;

import nodomain.freeyourgadget.gadgetbridge.devices.casio.gb001.AbstractCasioGB001DeviceCoordinator;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.DeviceSupport;
import nodomain.freeyourgadget.gadgetbridge.service.devices.casio.gprb1000.CasioGPRB1000DeviceSupport;

public abstract class AbstractCasioGPRB1000DeviceCoordinator extends AbstractCasioGB001DeviceCoordinator {
    @Override
    public String[] getSupportedLanguageSettings(final GBDevice device) {
        return null;
    }

    @NonNull
    @Override
    public DeviceSupport createDeviceSupport(final GBDevice device) {
        return new CasioGPRB1000DeviceSupport();
    }
}
