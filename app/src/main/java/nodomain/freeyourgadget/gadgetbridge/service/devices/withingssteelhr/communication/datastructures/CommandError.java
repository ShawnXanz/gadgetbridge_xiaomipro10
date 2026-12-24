package nodomain.freeyourgadget.gadgetbridge.service.devices.withingssteelhr.communication.datastructures;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;

public class CommandError extends WithingsStructure {
    private static final Logger LOG = LoggerFactory.getLogger(CommandError.class);

    private short command;
    private int errorCode;

    public short getCommand() {
        return command;
    }

    public int getErrorCode() {
        return errorCode;
    }

    @Override
    public short getLength() {
        return HEADER_SIZE + 6;
    }

    @Override
    protected void fillFromRawDataAsBuffer(final ByteBuffer rawDataBuffer) {
        if (rawDataBuffer.remaining() < 6) {
            LOG.warn("CommandError payload too short: {} bytes", rawDataBuffer.remaining());
            return;
        }

        command = rawDataBuffer.getShort();
        errorCode = rawDataBuffer.getInt();
    }

    @Override
    protected void fillinTypeSpecificData(final ByteBuffer buffer) {
        buffer.putShort(command);
        buffer.putInt(errorCode);
    }

    @Override
    public short getType() {
        return WithingsStructureType.COMMAND_ERROR;
    }
}
