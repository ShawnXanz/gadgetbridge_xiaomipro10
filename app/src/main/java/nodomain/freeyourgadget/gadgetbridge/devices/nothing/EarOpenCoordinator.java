package nodomain.freeyourgadget.gadgetbridge.devices.nothing;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.devices.nothing.prefs.NothingAudioMode;
import nodomain.freeyourgadget.gadgetbridge.devices.nothing.prefs.NothingEqualizer;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

public class EarOpenCoordinator extends AbstractEarCoordinator {
    @Override
    public boolean isExperimental() {
        // #6196 - not heavily tested
        return true;
    }

    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("Nothing ear (open)", Pattern.LITERAL | Pattern.CASE_INSENSITIVE);
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_nothing_ear_open;
    }

    @Override
    public boolean supportsFindDevicePerEarbud(@NonNull final GBDevice device) {
        // untested
        return true;
    }

    @Override
    public boolean incrementCounter() {
        return true;
    }

    @NonNull
    @Override
    public List<NothingAudioMode> getAudioModes() {
        return Collections.emptyList();
    }

    @NonNull
    @Override
    public List<NothingEqualizer> getEqualizerPresets() {
        return Arrays.asList(
            NothingEqualizer.POP,
            NothingEqualizer.ROCK,
            NothingEqualizer.ELECTRONIC,
            NothingEqualizer.ENHANCE_VOCALS,
            NothingEqualizer.CLASSICAL,
            NothingEqualizer.DIRAC
        );
    }

    @Override
    public boolean supportsUltraBass() {
        return true;
    }

    @Override
    public boolean supportsLowLatency() {
        return true;
    }
}
