package nodomain.freeyourgadget.gadgetbridge.service.devices.sennheiser.gaia

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.UUID

/**
 * Qualcomm GAIA version 3 as Sennheiser's newer headsets speak it over the serial port service
 * [SERVICE_UUID]. A frame is `FF 03 flags length vendor(2) command(2) payload`, big-endian, where the
 * length counts the payload only. Flag bit 0 appends an XOR checksum; neither the headset nor the
 * official app sets it, but frames that do are understood. Flag bit 1, a two-byte length, only exists
 * in version 4, which the official app negotiates for firmware updates; such frames are dropped.
 * Once the official app sets the Qualcomm transport parameter for the protocol version to 4, the
 * headset answers with version 4 frames, laid out the same; they are accepted as well.
 *
 * A command id is `feature(7) type(2) id(7)`. Type 0 is a command, 1 a notification, 2 its response
 * and 3 an error, so a response or notification shares the id of its command with the type bits
 * cleared.
 */
object SennheiserGaiaProtocol {
    private val LOG: Logger = LoggerFactory.getLogger(SennheiserGaiaProtocol::class.java)

    val SERVICE_UUID: UUID = UUID.fromString("a2129ff3-081b-4c45-8afe-469d9c4842ec")

    const val VENDOR_SENNHEISER = 0x0495

    const val TYPE_COMMAND = 0
    const val TYPE_NOTIFICATION = 1
    const val TYPE_RESPONSE = 2
    const val TYPE_ERROR = 3

    private const val SOF = 0xFF
    private const val VERSION = 0x03
    private val ACCEPTED_VERSIONS = intArrayOf(0x03, 0x04)
    private const val FLAG_CHECKSUM = 0x01
    private const val HEADER_LENGTH = 8
    private const val MAX_PAYLOAD = 0xFF
    private const val TYPE_MASK = 0x0180

    class Frame(val vendor: Int, val command: Int, val payload: ByteArray) {
        val type: Int get() = (command shr 7) and 0x03

        /** The id of the command this frame answers or notifies about. */
        val baseCommand: Int get() = command and TYPE_MASK.inv() and 0xFFFF
    }

    fun encode(command: Int, payload: ByteArray = byteArrayOf(), vendor: Int = VENDOR_SENNHEISER): ByteArray {
        require(payload.size <= MAX_PAYLOAD) { "GAIA payload too long: ${payload.size}" }
        return byteArrayOf(
            SOF.toByte(),
            VERSION.toByte(),
            0,
            payload.size.toByte(),
            (vendor shr 8).toByte(),
            vendor.toByte(),
            (command shr 8).toByte(),
            command.toByte(),
        ) + payload
    }

    /**
     * Reassembles frames from the RFCOMM byte stream. Frames are not escaped, so after anything that
     * does not parse the decoder drops a byte and resynchronises on the next start of frame.
     */
    class Decoder {
        private var buffer = ByteArray(0)

        /** Forgets a partial frame, so the next connection starts clean. */
        fun reset() {
            buffer = ByteArray(0)
        }

        fun decode(bytes: ByteArray): List<Frame> {
            buffer += bytes
            val frames = mutableListOf<Frame>()
            while (buffer.isNotEmpty()) {
                val start = buffer.indexOfFirst { it.toInt() and 0xFF == SOF }
                if (start < 0) {
                    discard(buffer.size)
                    break
                }
                if (start > 0) {
                    discard(start)
                }
                if (buffer.size < 4) {
                    break
                }
                val version = buffer[1].toInt() and 0xFF
                val flags = buffer[2].toInt() and 0xFF
                if (version !in ACCEPTED_VERSIONS || flags and FLAG_CHECKSUM.inv() != 0) {
                    discard(1)
                    continue
                }
                val length = buffer[3].toInt() and 0xFF
                val checksumLength = if (flags and FLAG_CHECKSUM != 0) 1 else 0
                val total = HEADER_LENGTH + length + checksumLength
                if (buffer.size < total) {
                    break
                }
                if (checksumLength != 0 && buffer.copyOfRange(0, total).fold(0) { acc, b -> acc xor (b.toInt() and 0xFF) } != 0) {
                    discard(1)
                    continue
                }
                frames.add(
                    Frame(
                        vendor = ((buffer[4].toInt() and 0xFF) shl 8) or (buffer[5].toInt() and 0xFF),
                        command = ((buffer[6].toInt() and 0xFF) shl 8) or (buffer[7].toInt() and 0xFF),
                        payload = buffer.copyOfRange(HEADER_LENGTH, HEADER_LENGTH + length),
                    )
                )
                buffer = buffer.copyOfRange(total, buffer.size)
            }
            return frames
        }

        private fun discard(count: Int) {
            LOG.warn("Discarding {} bytes that are not a GAIA frame", count)
            buffer = buffer.copyOfRange(count, buffer.size)
        }
    }
}
