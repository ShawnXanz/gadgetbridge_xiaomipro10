package nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.devices;

import android.content.Intent;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.util.Arrays;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEvent;
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceManager;
import nodomain.freeyourgadget.gadgetbridge.devices.soundcore.SoundcoreEarbudsCoordinator.AmbientSoundMode;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.protocol.impl.v1.SoundcoreProtocolImplV1;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SoundcoreQ20iProtocol extends SoundcoreProtocolImplV1 {
    private static final Logger LOG = LoggerFactory.getLogger(SoundcoreQ20iProtocol.class);

    // CMD_GET_DEVICE_INFO (0x0101) layout: [0] battery level (raw x 20 %), [1] charging,
    // [2..6] firmware "dd.dd", [7..22] serial, [23..34] equalizer,
    // [35..38] sound modes: ambient, noise canceling, transparency, custom noise canceling.
    private static final int MIN_DEVICE_INFO_LENGTH = 39;
    private static final int DEVICE_INFO_SOUND_MODES_OFFSET = 35;
    private static final int DEVICE_INFO_SOUND_MODES_LENGTH = 4;

    public SoundcoreQ20iProtocol(final GBDevice device) {
        super(device);
    }

    @Override
    protected GBDeviceEvent[] decodeDeviceInfo(final byte[] payload) {
        if (payload == null || payload.length < MIN_DEVICE_INFO_LENGTH) {
            LOG.warn("CMD_GET_DEVICE_INFO payload too short: {} bytes",
                    payload == null ? 0 : payload.length);
            return new GBDeviceEvent[0];
        }

        decodeAudioMode(Arrays.copyOfRange(payload,
                DEVICE_INFO_SOUND_MODES_OFFSET,
                DEVICE_INFO_SOUND_MODES_OFFSET + DEVICE_INFO_SOUND_MODES_LENGTH));

        return new GBDeviceEvent[]{
                handleBatteryInfo(payload[0], 0)[0],
                buildVersionInfo(payload, 2)
        };
    }

    /** Q20i reports one battery level in CMD_NOTIFY_BATTERY_INFO, not the earbud/case layout. */
    @Override
    protected GBDeviceEvent[] decodeBatteryInfo(final byte[] payload) {
        if (payload == null || payload.length < 1) {
            return new GBDeviceEvent[0];
        }
        return handleBatteryInfo(payload[0], 0);
    }

    /** The Q20i uses the 4-byte sound-mode layout; only the ambient mode byte is meaningful here. */
    @Override
    protected void decodeAudioMode(final byte[] payload) {
        if (payload.length < 1) {
            return;
        }
        getDevicePrefs().getPreferences().edit()
                .putString(
                        DeviceSettingsPreferenceConst.PREF_SOUNDCORE_AMBIENT_SOUND_CONTROL,
                        AmbientSoundMode.fromByte(payload[0]).toString()
                )
                .apply();
        refreshDevicePage();
    }

    @Override
    public byte[] encodeSendConfiguration(final String config) {
        switch (config) {
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_AMBIENT_SOUND_CONTROL:
                return encodeAudioMode();
            default:
                return super.encodeSendConfiguration(config);
        }
    }

    /**
     * The Q20i takes the full 4-byte sound-mode group and has no noise-canceling or transparency
     * sub-modes, so the remaining bytes are fixed.
     */
    private byte[] encodeAudioMode() {
        final AmbientSoundMode ambientSoundMode = AmbientSoundMode.fromPreference(
                getDevicePrefs().getString(
                        DeviceSettingsPreferenceConst.PREF_SOUNDCORE_AMBIENT_SOUND_CONTROL,
                        AmbientSoundMode.OFF.toString()
                )
        );

        final byte ambient = ambientSoundMode != null ? ambientSoundMode.toByte() : AmbientSoundMode.OFF.toByte();
        return encodeCommand(CMD_SET_AUDIO_MODE, new byte[]{ambient, 0x00, 0x01, 0x00});
    }

    // Device-initiated changes bypass the settings screen, so tell open pages to reread the prefs.
    private static void refreshDevicePage() {
        LocalBroadcastManager.getInstance(GBApplication.getContext())
                .sendBroadcast(new Intent(DeviceManager.ACTION_DEVICES_CHANGED));
    }
}
