package nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.devices;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEvent;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

public class SoundcoreLiberty4NCProtocol extends SoundcoreLibertyProtocol {
    private static final Logger LOG = LoggerFactory.getLogger(SoundcoreLiberty4NCProtocol.class);

    // Offset within CMD_GET_DEVICE_INFO payload for the dual connection boolean (0x01=on, 0x00=off).
    private static final int DEVICE_INFO_DUAL_CONNECTION_OFFSET = 147;

    public SoundcoreLiberty4NCProtocol(final GBDevice device) {
        super(device);
    }

    @Override
    protected GBDeviceEvent[] decodeDeviceInfo(final byte[] payload) {
        if (payload != null && payload.length > DEVICE_INFO_DUAL_CONNECTION_OFFSET) {
            onDualConnectionState(payload[DEVICE_INFO_DUAL_CONNECTION_OFFSET] == 0x01);
        } else {
            LOG.warn("CMD_GET_DEVICE_INFO payload too short for dual connection state: {} bytes",
                    payload == null ? 0 : payload.length);
        }
        return super.decodeDeviceInfo(payload);
    }

    /**
     * Environment detection, transportation mode
     */
    @Override
    protected byte[] getAdvancedAudioModeTrailer() {
        return new byte[]{0x01, 0x00};
    }
}
