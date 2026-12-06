package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services;

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class XiaomiWatchfaceServiceTest {
    @Test
    public void numericIdsSurviveTheAppManagerUuidRoundTrip() {
        assertEquals("012345678901", XiaomiWatchfaceService.toWatchfaceId(
                XiaomiWatchfaceService.toWatchfaceUUID("012345678901")));
        assertThrows(IllegalArgumentException.class, () -> XiaomiWatchfaceService.toWatchfaceUUID(""));
        assertThrows(IllegalArgumentException.class, () -> XiaomiWatchfaceService.toWatchfaceUUID("1".repeat(33)));
    }

    @Test
    public void ignoresStaleInstallResponsesAfterReconnect() {
        final XiaomiWatchfaceService service = new XiaomiWatchfaceService(null);
        service.initialize();
        for (final int status : new int[]{0, 1}) {
            service.handleCommand(XiaomiProto.Command.newBuilder()
                    .setType(XiaomiWatchfaceService.COMMAND_TYPE)
                    .setSubtype(XiaomiWatchfaceService.CMD_WATCHFACE_INSTALL)
                    .setWatchface(XiaomiProto.Watchface.newBuilder().setInstallStatus(status))
                    .build());
        }
    }
}
