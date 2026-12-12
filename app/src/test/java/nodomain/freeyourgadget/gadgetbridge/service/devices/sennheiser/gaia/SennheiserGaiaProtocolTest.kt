package nodomain.freeyourgadget.gadgetbridge.service.devices.sennheiser.gaia

import nodomain.freeyourgadget.gadgetbridge.service.devices.sennheiser.gaia.SennheiserGaiaProtocol.Frame
import nodomain.freeyourgadget.gadgetbridge.util.GB
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** Frames taken from a Bluetooth HCI snoop of the official app talking to a MOMENTUM True Wireless 4. */
class SennheiserGaiaProtocolTest {
    @Test
    fun encodesCommandsLikeTheOfficialApp() {
        assertArrayEquals(GB.hexStringToByteArray("ff03000004951201"), SennheiserGaiaProtocol.encode(0x1201))
        assertArrayEquals(GB.hexStringToByteArray("ff0300010495000703"), SennheiserGaiaProtocol.encode(0x0007, byteArrayOf(0x03)))
        assertArrayEquals(GB.hexStringToByteArray("ff0300010495180401"), SennheiserGaiaProtocol.encode(0x1804, byteArrayOf(0x01)))
        assertArrayEquals(GB.hexStringToByteArray("ff03000204951a000100"), SennheiserGaiaProtocol.encode(0x1A00, byteArrayOf(0x01, 0x00)))
    }

    @Test
    fun decodesSplitFramesOfVersion3And4() {
        val decoder = SennheiserGaiaProtocol.Decoder()
        val stream = GB.hexStringToByteArray(
            "ff03000604951301000500060003" +
                "ff04000304950683505064" +
                "ff04000004951b04"
        )
        val frames = decoder.decode(stream.copyOfRange(0, 17)) + decoder.decode(stream.copyOfRange(17, stream.size))
        assertEquals(
            listOf("0495 1301 rsp 1201 000500060003", "0495 0683 ntf 0603 505064", "0495 1b04 rsp 1a04 "),
            frames.map(::describe),
        )
    }

    @Test
    fun decodesErrors() {
        val frames = SennheiserGaiaProtocol.Decoder().decode(GB.hexStringToByteArray("ff0400010495278100"))
        assertEquals(listOf("0495 2781 err 2601 00"), frames.map(::describe))
    }

    @Test
    fun resynchronisesAfterGarbage() {
        val frames = SennheiserGaiaProtocol.Decoder().decode(GB.hexStringToByteArray("0012ff7fff04000104951a8501"))
        assertEquals(listOf("0495 1a85 ntf 1a05 01"), frames.map(::describe))
    }

    @Test
    fun checksChecksums() {
        val decoder = SennheiserGaiaProtocol.Decoder()
        assertEquals(emptyList<Frame>(), decoder.decode(GB.hexStringToByteArray("ff030101049518850100")))
        assertEquals(
            listOf("0495 1a85 ntf 1a05 01"),
            decoder.decode(GB.hexStringToByteArray("ff03010104951a8501f3")).map(::describe),
        )
    }

    @Test
    fun dropsFramesWithATwoByteLength() {
        // Made up: flag bit 1 is only used for firmware updates, which this never negotiates.
        val frames = SennheiserGaiaProtocol.Decoder().decode(GB.hexStringToByteArray("ff0402000104951a8501ff04000104951a8501"))
        assertEquals(listOf("0495 1a85 ntf 1a05 01"), frames.map(::describe))
    }

    @Test
    fun forgetsAPartialFrameOnReset() {
        val decoder = SennheiserGaiaProtocol.Decoder()
        assertEquals(emptyList<Frame>(), decoder.decode(GB.hexStringToByteArray("ff0400030495068350")))
        decoder.reset()
        assertEquals(
            listOf("0495 1301 rsp 1201 000500060003"),
            decoder.decode(GB.hexStringToByteArray("ff03000604951301000500060003")).map(::describe),
        )
    }

    private fun describe(frame: Frame): String = String.format(
        "%04x %04x %s %04x %s",
        frame.vendor,
        frame.command,
        listOf("cmd", "ntf", "rsp", "err")[frame.type],
        frame.baseCommand,
        frame.payload.joinToString("") { String.format("%02x", it) },
    )
}
