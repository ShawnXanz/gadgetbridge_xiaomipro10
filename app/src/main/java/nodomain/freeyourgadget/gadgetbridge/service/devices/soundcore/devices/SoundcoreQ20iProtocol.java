package nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.devices;

import java.util.Arrays;

import kotlin.ranges.IntRange;

import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEvent;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventUpdatePreferences;
import nodomain.freeyourgadget.gadgetbridge.devices.soundcore.SoundcoreEarbudsCoordinator;
import nodomain.freeyourgadget.gadgetbridge.devices.soundcore.SoundcoreEarbudsCoordinator.AmbientSoundMode;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.SoundcoreEqualizer;
import nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.SoundcoreEqualizerPresets;
import nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.SoundcorePacket;
import nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.protocol.impl.v1.SoundcoreProtocolImplV1;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SoundcoreQ20iProtocol extends SoundcoreProtocolImplV1 {
    private static final Logger LOG = LoggerFactory.getLogger(SoundcoreQ20iProtocol.class);

    // The official app sets the equalizer with the compact 0x8302 payload.
    private static final short CMD_SET_EQUALIZER = (short) 0x8302;
    // Carries the preset id the device switched to by itself (double press of the headphone button).
    private static final short CMD_NOTIFY_EQUALIZER = (short) 0x0102;

    // Preset ids the Q20i uses instead of the plain preset index.
    private static final int PRESET_ID_BASS_BOOST = 0x7e7e;
    private static final int PRESET_ID_CUSTOM = 0xffff;

    // CMD_GET_DEVICE_INFO (0x0101) layout: [0] battery level (raw x 20 %), [1] charging,
    // [2..6] firmware "dd.dd", [7..22] serial, [23..24] equalizer preset LE u16,
    // [25..34] 10 band bytes (0x78 + 10 * dB),
    // [35..38] sound modes: ambient, noise canceling, transparency, custom noise canceling.
    private static final int MIN_DEVICE_INFO_LENGTH = 39;
    private static final int DEVICE_INFO_PRESET_OFFSET = 23;
    private static final int DEVICE_INFO_BANDS_OFFSET = 25;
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

        decodeEqualizer(payload);
        final GBDeviceEvent[] audioModeEvents = decodeAudioModeEvents(Arrays.copyOfRange(payload,
                DEVICE_INFO_SOUND_MODES_OFFSET,
                DEVICE_INFO_SOUND_MODES_OFFSET + DEVICE_INFO_SOUND_MODES_LENGTH));

        return concat(new GBDeviceEvent[]{
                handleBatteryInfo(payload[0], 0)[0],
                buildVersionInfo(payload, 2)
        }, audioModeEvents);
    }

    /** Q20i reports one battery level in CMD_NOTIFY_BATTERY_INFO, not the earbud/case layout. */
    @Override
    protected GBDeviceEvent[] decodeBatteryInfo(final byte[] payload) {
        if (payload == null || payload.length < 1) {
            return new GBDeviceEvent[0];
        }
        return handleBatteryInfo(payload[0], 0);
    }

    @Override
    protected GBDeviceEvent[] decodeCommand(final short command, final byte[] payload) {
        if (command == CMD_NOTIFY_EQUALIZER) {
            if (payload.length < 2) {
                return new GBDeviceEvent[0];
            }
            final int preset = presetIndex(presetId(payload, 0));
            LOG.debug("Device switched equalizer preset to {}", preset);
            return new GBDeviceEvent[]{
                    new GBDeviceEventUpdatePreferences(
                            DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_PRESET,
                            String.valueOf(preset))
            };
        }
        return super.decodeCommand(command, payload);
    }

    /** The base dispatches CMD_NOTIFY_AUDIO_MODE straight to decodeAudioMode, so intercept it here. */
    @Override
    public GBDeviceEvent[] decodeResponse(final byte[] responseData) {
        final SoundcorePacket packet = decodePacket(responseData);
        if (packet != null && packet.getCommand() == CMD_NOTIFY_AUDIO_MODE) {
            return decodeAudioModeEvents(packet.getPayload());
        }
        return super.decodeResponse(responseData);
    }

    /** The Q20i uses the 4-byte sound-mode layout; only the ambient mode byte is meaningful here. */
    private GBDeviceEvent[] decodeAudioModeEvents(final byte[] payload) {
        if (payload.length < 1) {
            return new GBDeviceEvent[0];
        }
        return new GBDeviceEvent[]{
                new GBDeviceEventUpdatePreferences(
                        DeviceSettingsPreferenceConst.PREF_SOUNDCORE_AMBIENT_SOUND_CONTROL,
                        AmbientSoundMode.fromByte(payload[0]).toString()
                )
        };
    }

    private static GBDeviceEvent[] concat(final GBDeviceEvent[] first, final GBDeviceEvent[] second) {
        final GBDeviceEvent[] result = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    @Override
    public byte[] encodeSendConfiguration(final String config) {
        switch (config) {
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_AMBIENT_SOUND_CONTROL:
                return encodeAudioMode();
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_PRESET:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND1_VALUE:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND2_VALUE:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND3_VALUE:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND4_VALUE:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND5_VALUE:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND6_VALUE:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND7_VALUE:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND8_VALUE:
            case DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_BAND9_VALUE:
                return encodeEqualizer();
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

    private byte[] encodeEqualizer() {
        final Prefs prefs = getDevicePrefs();
        final int preset = Integer.parseInt(
                prefs.getString(DeviceSettingsPreferenceConst.PREF_SOUNDCORE_EQUALIZER_PRESET, "0"));

        final SoundcoreEqualizer named = SoundcoreEqualizerPresets.fromIndex(preset);
        if (named != null && named.getBands() != null && named.getTails() != null) {
            return encodeCommand(CMD_SET_EQUALIZER, withPresetId(
                    SoundcoreEqualizer.buildPayloadCompact(preset, named.getBands(), named.getTails()),
                    preset));
        }

        final SoundcoreEarbudsCoordinator coordinator =
                (SoundcoreEarbudsCoordinator) getDevice().getDeviceCoordinator();
        final IntRange volumeRange = coordinator.getEqualizerVolumeRange();
        final int[] bands = new int[8];
        for (int i = 0; i < bands.length; i++) {
            final int value = prefs.getInt(SoundcoreEqualizer.EQUALIZER_PREFS_VALUE[i], 0);
            bands[i] = Math.max(volumeRange.getFirst(), Math.min(volumeRange.getLast(), value));
        }
        return encodeCommand(CMD_SET_EQUALIZER, withPresetId(
                SoundcoreEqualizer.buildCustomPayload(bands, true),
                SoundcoreEqualizerPresets.CUSTOM.getIndex()));
    }

    private void decodeEqualizer(final byte[] payload) {
        final SoundcoreEqualizer decoded = SoundcoreEqualizer.fromPayload(
                payload, DEVICE_INFO_PRESET_OFFSET, DEVICE_INFO_BANDS_OFFSET);
        if (decoded == null) {
            return;
        }
        final int preset = presetIndex(presetId(payload, DEVICE_INFO_PRESET_OFFSET));
        storeEqualizer(new SoundcoreEqualizer(preset, presetLabel(preset), decoded.getBands(), null));
    }

    private static int presetLabel(final int preset) {
        final SoundcoreEqualizer known = SoundcoreEqualizerPresets.fromIndex(preset);
        return known != null ? known.getLabel() : SoundcoreEqualizerPresets.CUSTOM.getLabel();
    }

    private static int presetId(final byte[] payload, final int offset) {
        return (payload[offset] & 0xff) | ((payload[offset + 1] & 0xff) << 8);
    }

    /**
     * The Q20i reports the preset as a 16-bit id: 0x0000..0x0015 for the 22 named presets,
     * 0x7e7e for Bass Booster and 0xffff for a custom curve.
     */
    private static int presetIndex(final int deviceId) {
        if (deviceId == PRESET_ID_BASS_BOOST) {
            return SoundcoreEqualizerPresets.BASS_BOOST.getIndex();
        }
        if (deviceId <= 0x15) {
            return deviceId;
        }
        return SoundcoreEqualizerPresets.CUSTOM.getIndex();
    }

    private static int devicePresetId(final int preset) {
        if (preset == SoundcoreEqualizerPresets.BASS_BOOST.getIndex()) {
            return PRESET_ID_BASS_BOOST;
        }
        if (preset == SoundcoreEqualizerPresets.CUSTOM.getIndex()) {
            return PRESET_ID_CUSTOM;
        }
        return preset;
    }

    private static byte[] withPresetId(final byte[] payload, final int preset) {
        final int id = devicePresetId(preset);
        payload[0] = (byte) id;
        payload[1] = (byte) (id >> 8);
        return payload;
    }
}
