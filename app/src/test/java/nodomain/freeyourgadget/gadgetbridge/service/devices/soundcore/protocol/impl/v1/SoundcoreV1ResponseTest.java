package nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.protocol.impl.v1;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import org.junit.Rule;
import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.activities.multipoint.MultipointDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.SoundcoreEqualizer;
import nodomain.freeyourgadget.gadgetbridge.util.StringUtils;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEvent;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventBatteryInfo;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventVersionInfo;
import nodomain.freeyourgadget.gadgetbridge.devices.MockCoordinatorDependencies;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.devices.soundcore.SoundcoreAeroFit2Coordinator;
import nodomain.freeyourgadget.gadgetbridge.devices.soundcore.SoundcoreLiberty3ProCoordinator;
import nodomain.freeyourgadget.gadgetbridge.devices.soundcore.SoundcoreLiberty4NCCoordinator;
import nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.devices.SoundcoreLiberty4NCProtocol;
import nodomain.freeyourgadget.gadgetbridge.service.devices.soundcore.devices.SoundcoreLibertyProtocol;

public class SoundcoreV1ResponseTest {
    // Device info payload of a Liberty 4 NC (A3947), from the OpenSCQ30 test suite
    private static final String LIBERTY_4_NC_DEVICE_INFO =
            "01010204000030352e383830352e383833393437423636324644434345454538" +
            "30302e3030fefe78787878787878787878ffffffffffffffffffff000170758c" +
            "94968e86833c3c70758c94968e86833c3c686422400070758c94968e86833c3c" +
            "70758c94968e86833c3c00001211661165113211331144114400210020350050" +
            "010001010300000000ff0102310100000100000100015001000001010101ff";
    // Paired device entries: length, connected flag, little-endian address, zero-padded name
    private static final String PIXEL_6A = "28016614922c3ad4506978656c203661000000000000000000000000000000000000000000000000";
    private static final String PIXEL_7A = "28006714922c3ad4506978656c203761000000000000000000000000000000000000000000000000";

    @Rule
    public final MockCoordinatorDependencies coordinatorDependencies = new MockCoordinatorDependencies();

    @Test
    public void centralDispatcherRoutesBatteryNotificationsToHook() {
        final TestProtocol protocol = new TestProtocol();

        final GBDeviceEvent[] events = protocol.decodeResponse(
                devicePacket(SoundcoreProtocolImplV1.CMD_NOTIFY_BATTERY_INFO, new byte[]{1, 2, 3})
        );

        assertNotNull(events);
        assertEquals(1, events.length);
        assertEquals(SoundcoreProtocolImplV1.CMD_NOTIFY_BATTERY_INFO, protocol.lastCommand);
        assertEquals(3, protocol.lastPayloadLength);
    }

    @Test
    public void handleBatteryInfoBuildsLeftAndRightForTwoBytePayload() {
        final TestProtocol protocol = new TestProtocol();

        final GBDeviceEvent[] events = protocol.batteryInfo(new byte[]{2, 3});

        assertEquals(2, events.length);
        assertEquals(40, ((GBDeviceEventBatteryInfo) events[0]).level);
        assertEquals(60, ((GBDeviceEventBatteryInfo) events[1]).level);
    }

    @Test
    public void handleBatteryInfoBuildsLeftRightAndCaseForThreeBytePayload() {
        final TestProtocol protocol = new TestProtocol();

        final GBDeviceEvent[] events = protocol.batteryInfo(new byte[]{1, 2, 3});

        assertEquals(3, events.length);
        assertEquals(1, ((GBDeviceEventBatteryInfo) events[0]).batteryIndex);
        assertEquals(2, ((GBDeviceEventBatteryInfo) events[1]).batteryIndex);
        assertEquals(0, ((GBDeviceEventBatteryInfo) events[2]).batteryIndex);
        assertEquals(20, ((GBDeviceEventBatteryInfo) events[0]).level);
        assertEquals(40, ((GBDeviceEventBatteryInfo) events[1]).level);
        assertEquals(60, ((GBDeviceEventBatteryInfo) events[2]).level);
    }

    @Test
    public void handleBatteryInfoIgnoresBytesAfterCase() {
        final TestProtocol protocol = new TestProtocol();

        final GBDeviceEvent[] events = protocol.batteryInfo(new byte[]{1, 2, 3, 4, 5});

        assertEquals(3, events.length);
        assertEquals(1, ((GBDeviceEventBatteryInfo) events[0]).batteryIndex);
        assertEquals(2, ((GBDeviceEventBatteryInfo) events[1]).batteryIndex);
        assertEquals(0, ((GBDeviceEventBatteryInfo) events[2]).batteryIndex);
        assertEquals(20, ((GBDeviceEventBatteryInfo) events[0]).level);
        assertEquals(40, ((GBDeviceEventBatteryInfo) events[1]).level);
        assertEquals(60, ((GBDeviceEventBatteryInfo) events[2]).level);
    }

    @Test
    public void batteryInfoRejectsNullAndShortPayloads() {
        final TestProtocol protocol = new TestProtocol();

        for (final byte[] payload : new byte[][]{null, new byte[0], new byte[]{1}}) {
            assertEquals(0, protocol.batteryInfo(payload).length);
            assertEquals(0, protocol.defaultBatteryInfo(payload).length);
        }
    }

    @Test
    public void batteryNotificationAcceptsTrailingBytes() {
        final TestLibertyProtocol protocol = new TestLibertyProtocol();

        final GBDeviceEvent[] events = protocol.decodeResponse(
                devicePacket(SoundcoreProtocolImplV1.CMD_NOTIFY_BATTERY_INFO, new byte[]{1, 2, 3, 4})
        );

        assertEquals(3, events.length);
        assertEquals(20, ((GBDeviceEventBatteryInfo) events[0]).level);
        assertEquals(40, ((GBDeviceEventBatteryInfo) events[1]).level);
        assertEquals(60, ((GBDeviceEventBatteryInfo) events[2]).level);
    }

    @Test
    public void batteryNotificationRejectsShortPayloads() {
        final TestLibertyProtocol protocol = new TestLibertyProtocol();

        for (final byte[] payload : new byte[][]{new byte[0], new byte[]{1}}) {
            assertEquals(0, protocol.decodeResponse(
                    devicePacket(SoundcoreProtocolImplV1.CMD_NOTIFY_BATTERY_INFO, payload)
            ).length);
        }
    }

    @Test
    public void nullAndMalformedPacketsRemainUnsupported() {
        final TestProtocol protocol = new TestProtocol();

        assertNull(protocol.decodeResponse(null));
        assertNull(protocol.decodeResponse(new byte[]{0x00}));
    }

    @Test
    public void libertyDecodesBatteryScalingAndOffsetSixDeviceInfo() {
        final TestLibertyProtocol protocol = new TestLibertyProtocol();
        final byte[] info = new byte[32];
        info[2] = 2;
        info[3] = 3;
        putAscii(info, 6, "01.01");
        putAscii(info, 11, "02.02");
        putAscii(info, 16, "1234567890123456");

        final GBDeviceEvent[] infoEvents = protocol.decodeResponse(
                devicePacket(SoundcoreProtocolImplV1.CMD_GET_DEVICE_INFO, info)
        );
        assertEquals(3, infoEvents.length);
        assertEquals(40, ((GBDeviceEventBatteryInfo) infoEvents[0]).level);
        assertEquals(60, ((GBDeviceEventBatteryInfo) infoEvents[1]).level);
        final GBDeviceEventVersionInfo versionInfo = (GBDeviceEventVersionInfo) infoEvents[2];
        assertEquals("01.01", versionInfo.fwVersion);
        assertEquals("02.02", versionInfo.fwVersion2);
        assertEquals("1234567890123456", versionInfo.hwVersion);

        final GBDeviceEvent[] batteryEvents = protocol.decodeResponse(
                devicePacket(SoundcoreProtocolImplV1.CMD_NOTIFY_BATTERY_INFO, new byte[]{1, 2, 3})
        );
        assertEquals(3, batteryEvents.length);
        assertEquals(1, ((GBDeviceEventBatteryInfo) batteryEvents[0]).batteryIndex);
        assertEquals(2, ((GBDeviceEventBatteryInfo) batteryEvents[1]).batteryIndex);
        assertEquals(0, ((GBDeviceEventBatteryInfo) batteryEvents[2]).batteryIndex);
        assertEquals(20, ((GBDeviceEventBatteryInfo) batteryEvents[0]).level);
        assertEquals(40, ((GBDeviceEventBatteryInfo) batteryEvents[1]).level);
        assertEquals(60, ((GBDeviceEventBatteryInfo) batteryEvents[2]).level);
    }

    @Test
    public void aeroFitKeepsItsOneBasedTenPercentBatteryEncoding() {
        final GBDevice device = org.mockito.Mockito.mock(GBDevice.class);
        org.mockito.Mockito.when(device.getDeviceCoordinator()).thenReturn(new SoundcoreAeroFit2Coordinator());
        final SoundcoreProtocolImplV1 protocol = new SoundcoreAeroFit2Coordinator().createProtocol(device);
        final byte[] info = new byte[30];
        info[2] = 0;
        info[3] = 9;
        putAscii(info, 4, "12.34");
        putAscii(info, 9, "56.78");
        putAscii(info, 14, "1234567890123456");

        final GBDeviceEvent[] events = protocol.decodeResponse(
                devicePacket(SoundcoreProtocolImplV1.CMD_GET_DEVICE_INFO, info)
        );

        assertEquals(10, ((GBDeviceEventBatteryInfo) events[0]).level);
        assertEquals(100, ((GBDeviceEventBatteryInfo) events[1]).level);
    }

    @Test
    public void compactEqualizerResponseStoresPresetAndBands() {
        final TestProtocol protocol = new TestProtocol();
        protocol.decodeResponse(devicePacket((short) 0x8302, StringUtils.hexToBytes(
                "040096966464788c96a078007a7c7477787a797d7800")));

        assertNotNull(protocol.lastEqualizer);
        assertEquals(4, protocol.lastEqualizer.getIndex());
        assertArrayEquals(new int[]{3, 3, -2, -2, 0, 2, 3, 4, 0},
                protocol.lastEqualizer.getBands());
    }

    @Test
    public void compactEqualizerIgnoresAcknowledgementsAndTruncatedPayloads() {
        final TestProtocol protocol = new TestProtocol();
        for (int length = 0; length < 22; length++) {
            protocol.decodeResponse(devicePacket((short) 0x8302, new byte[length]));
            assertNull(protocol.lastEqualizer);
        }
    }

    @Test
    public void fullEqualizerResponseKeepsItsBandOffsetAndMinimumLength() {
        final TestProtocol protocol = new TestProtocol();
        protocol.decodeResponse(devicePacket(SoundcoreProtocolImplV1.CMD_SET_EQUALIZER, new byte[89]));
        assertNull(protocol.lastEqualizer);
        protocol.decodeResponse(devicePacket(SoundcoreProtocolImplV1.CMD_SET_EQUALIZER,
                SoundcoreEqualizer.buildPayload(4,
                        new int[]{3, 3, -2, -2, 0, 2, 3, 4}, new int[9])));

        assertNotNull(protocol.lastEqualizer);
        assertEquals(4, protocol.lastEqualizer.getIndex());
        assertArrayEquals(new int[]{3, 3, -2, -2, 0, 2, 3, 4, 0},
                protocol.lastEqualizer.getBands());
    }

    @Test
    public void liberty4NcReadsDualConnectionFromDeviceInfo() {
        final TestLiberty4NCProtocol protocol = new TestLiberty4NCProtocol();
        final byte[] info = StringUtils.hexToBytes(LIBERTY_4_NC_DEVICE_INFO);

        final GBDeviceEvent[] events = protocol.decodeResponse(
                devicePacket(SoundcoreProtocolImplV1.CMD_GET_DEVICE_INFO, info));
        assertEquals(Boolean.TRUE, protocol.dualConnection);
        assertEquals(3, events.length);
        assertEquals("05.88", ((GBDeviceEventVersionInfo) events[2]).fwVersion);

        info[147] = 0;
        protocol.decodeResponse(devicePacket(SoundcoreProtocolImplV1.CMD_GET_DEVICE_INFO, info));
        assertEquals(Boolean.FALSE, protocol.dualConnection);
    }

    @Test
    public void liberty4NcKeepsVersionInfoWhenDeviceInfoIsShort() {
        final TestLiberty4NCProtocol protocol = new TestLiberty4NCProtocol();
        final byte[] info = java.util.Arrays.copyOf(StringUtils.hexToBytes(LIBERTY_4_NC_DEVICE_INFO), 147);

        assertEquals(3, protocol.decodeResponse(
                devicePacket(SoundcoreProtocolImplV1.CMD_GET_DEVICE_INFO, info)).length);
        assertNull(protocol.dualConnection);
    }

    @Test
    public void pairedDevicesInOnePacket() {
        final TestLiberty4NCProtocol protocol = new TestLiberty4NCProtocol();

        protocol.decodeResponse(pairedDevicesPacket("0101" + PIXEL_6A + PIXEL_7A));

        assertEquals(2, protocol.devices.size());
        assertDevice(protocol.devices.get(0), "D4:3A:2C:92:14:66", "Pixel 6a", true);
        assertDevice(protocol.devices.get(1), "D4:3A:2C:92:14:67", "Pixel 7a", false);
    }

    @Test
    public void liberty4NcDoesNotOfferToForgetDevices() {
        final TestLiberty4NCProtocol protocol = new TestLiberty4NCProtocol();

        protocol.decodeResponse(pairedDevicesPacket("0101" + PIXEL_6A));

        assertEquals(1, protocol.devices.size());
        assertFalse(protocol.devices.get(0).getCanForget());
    }

    @Test
    public void pairedDevicesSplitOverPacketsAreAccumulated() {
        final TestLiberty4NCProtocol protocol = new TestLiberty4NCProtocol();

        protocol.decodeResponse(pairedDevicesPacket("0201" + PIXEL_6A));
        protocol.decodeResponse(pairedDevicesPacket("0202" + PIXEL_7A));
        assertEquals(2, protocol.devices.size());
        assertDevice(protocol.devices.get(0), "D4:3A:2C:92:14:66", "Pixel 6a", true);
        assertDevice(protocol.devices.get(1), "D4:3A:2C:92:14:67", "Pixel 7a", false);

        // The first packet of the next list replaces the previous one
        protocol.decodeResponse(pairedDevicesPacket("0101" + PIXEL_7A));
        assertEquals(1, protocol.devices.size());
        assertDevice(protocol.devices.get(0), "D4:3A:2C:92:14:67", "Pixel 7a", false);
    }

    @Test
    public void pairedDeviceWithTruncatedPaddingIsKept() {
        final TestLiberty4NCProtocol protocol = new TestLiberty4NCProtocol();

        protocol.decodeResponse(pairedDevicesPacket(
                "0101" + PIXEL_6A + PIXEL_7A.substring(0, PIXEL_7A.length() - 8)));

        assertEquals(2, protocol.devices.size());
        assertDevice(protocol.devices.get(1), "D4:3A:2C:92:14:67", "Pixel 7a", false);
    }

    @Test
    public void multipointCommandsUseDeviceAddressOrder() {
        final TestLiberty4NCProtocol protocol = new TestLiberty4NCProtocol();
        final String address = "D4:3A:2C:92:14:66";

        assertArrayEquals(StringUtils.hexToBytes("08ee0000000b8110006614922c3ad4d8"),
                protocol.encodeDisconnectDevice(address));
        assertArrayEquals(StringUtils.hexToBytes("08ee0000000b8210006614922c3ad4d9"),
                protocol.encodeConnectDevice(address));
        assertArrayEquals(StringUtils.hexToBytes("08ee0000000b8310006614922c3ad4da"),
                protocol.encodeForgetDevice(address));
        assertArrayEquals(StringUtils.hexToBytes("08ee0000000b840b000191"),
                protocol.encodeDualConnection(true));
    }

    private static void assertDevice(final MultipointDevice device, final String address,
                                     final String name, final boolean connected) {
        assertEquals(address, device.getAddress());
        assertEquals(name, device.getName());
        assertEquals(connected, device.isConnected());
    }

    private static byte[] pairedDevicesPacket(final String payload) {
        return devicePacket(SoundcoreProtocolImplV1.CMD_NOTIFY_PAIRED_DEVICES, StringUtils.hexToBytes(payload));
    }

    private static void putAscii(final byte[] target, final int offset, final String value) {
        final byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        System.arraycopy(bytes, 0, target, offset, bytes.length);
    }

    private static byte[] devicePacket(final short command, final byte[] payload) {
        final ByteBuffer packet = ByteBuffer.allocate(10 + payload.length).order(ByteOrder.LITTLE_ENDIAN);
        packet.putShort((short) 0xff09);
        packet.putShort((short) 0x0000);
        packet.put((byte) 0x01);
        packet.putShort(command);
        packet.putShort((short) (10 + payload.length));
        packet.put(payload);
        byte checksum = 0;
        for (final byte value : packet.array()) {
            checksum += value;
        }
        packet.put(checksum);
        return packet.array();
    }

    private static GBDevice libertyDevice() {
        final GBDevice device = org.mockito.Mockito.mock(GBDevice.class);
        org.mockito.Mockito.when(device.getDeviceCoordinator()).thenReturn(new SoundcoreLiberty3ProCoordinator());
        return device;
    }

    private static GBDevice liberty4NcDevice() {
        final GBDevice device = org.mockito.Mockito.mock(GBDevice.class);
        org.mockito.Mockito.when(device.getDeviceCoordinator()).thenReturn(new SoundcoreLiberty4NCCoordinator());
        return device;
    }

    private static final class TestProtocol extends SoundcoreProtocolImplV1 {
        private SoundcoreEqualizer lastEqualizer;

        @Override
        protected void storeEqualizer(final SoundcoreEqualizer equalizer) {
            lastEqualizer = equalizer;
        }

        private short lastCommand;
        private int lastPayloadLength;

        private TestProtocol() {
            super(libertyDevice());
        }

        @Override
        protected GBDeviceEvent[] decodeBatteryInfo(final byte[] payload) {
            lastCommand = CMD_NOTIFY_BATTERY_INFO;
            lastPayloadLength = payload.length;
            return new GBDeviceEvent[]{new GBDeviceEventBatteryInfo()};
        }

        private GBDeviceEvent[] defaultBatteryInfo(final byte[] payload) {
            return super.decodeBatteryInfo(payload);
        }

        private GBDeviceEvent[] batteryInfo(final byte[] payload) {
            return handleBatteryInfo(payload);
        }

    }

    private static final class TestLibertyProtocol extends SoundcoreLibertyProtocol {
        private TestLibertyProtocol() {
            super(libertyDevice());
        }
    }

    private static final class TestLiberty4NCProtocol extends SoundcoreLiberty4NCProtocol {
        private Boolean dualConnection;
        private List<MultipointDevice> devices = new ArrayList<>();

        private TestLiberty4NCProtocol() {
            super(liberty4NcDevice());
        }

        @Override
        protected void onDualConnectionState(final boolean enabled) {
            dualConnection = enabled;
        }

        @Override
        public void broadcastMultipointList(final List<MultipointDevice> devices) {
            this.devices = devices;
        }
    }

}
