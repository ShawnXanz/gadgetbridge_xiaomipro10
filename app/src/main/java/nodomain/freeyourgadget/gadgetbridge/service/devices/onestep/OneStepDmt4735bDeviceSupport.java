/*  Copyright (C) 2026 Gadgetbridge contributors

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.service.devices.onestep;

import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.UUID;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericTemperatureSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericTemperatureSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.TemperatureSample;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.service.btle.AbstractBTLEDeviceSupport;
import nodomain.freeyourgadget.gadgetbridge.service.btle.AbstractBTLESingleDeviceSupport;
import nodomain.freeyourgadget.gadgetbridge.service.btle.GattService;
import nodomain.freeyourgadget.gadgetbridge.service.btle.TransactionBuilder;

public class OneStepDmt4735bDeviceSupport extends AbstractBTLESingleDeviceSupport {
    private static final Logger LOG = LoggerFactory.getLogger(OneStepDmt4735bDeviceSupport.class);

    private static final UUID SERVICE_DMT = UUID.fromString(String.format(AbstractBTLEDeviceSupport.BASE_UUID, "fff0"));
    private static final UUID CHARACTERISTIC_MEASUREMENT = UUID.fromString(String.format(AbstractBTLEDeviceSupport.BASE_UUID, "fff1"));
    private volatile byte[] lastMeasurementPacket;
    private volatile long lastMeasurementTimestampMillis;

    public OneStepDmt4735bDeviceSupport() {
        super(LOG);
        addSupportedService(GattService.SERVICE_GAP.uuid);
        addSupportedService(GattService.SERVICE_GATT.uuid);
        addSupportedService(GattService.SERVICE_DEVICE_INFORMATION.uuid);
        addSupportedService(SERVICE_DMT);
    }

    @Override
    public boolean useAutoConnect() {
        return false;
    }

    @Override
    protected TransactionBuilder initializeDevice(final TransactionBuilder builder) {
        builder.setDeviceState(GBDevice.State.INITIALIZING);
        // The DMT-4735B sends a measurement notification on FFF1 after measurement completes.
        // Do not write to the undocumented command characteristics (FFF2-FFF4).
        builder.notify(CHARACTERISTIC_MEASUREMENT, true);
        builder.setDeviceState(GBDevice.State.INITIALIZED);
        return builder;
    }

    @Override
    public boolean onCharacteristicChanged(
            final BluetoothGatt gatt,
            final BluetoothGattCharacteristic characteristic,
            final byte[] value
    ) {
        if (super.onCharacteristicChanged(gatt, characteristic, value)) {
            return true;
        }

        if (!CHARACTERISTIC_MEASUREMENT.equals(characteristic.getUuid())) {
            return false;
        }

        final Float temperatureCelsius = OneStepDmt4735bPacket.parseTemperatureCelsius(value);
        if (temperatureCelsius == null) {
            LOG.warn("Ignoring malformed or implausible DMT-4735B FFF1 notification (length={})", value == null ? 0 : value.length);
            return true;
        }

        // The device was observed sending the same FFF1 packet three times in quick succession.
        // Treat identical packets within this window as one measurement; different packets
        // (or the next valid measurement) remain eligible to be stored.
        final long now = System.currentTimeMillis();
        if (java.util.Arrays.equals(lastMeasurementPacket, value)
                && now - lastMeasurementTimestampMillis < 10_000L) {
            LOG.debug("Ignoring duplicate DMT-4735B FFF1 notification for {} C", temperatureCelsius);
            return true;
        }
        lastMeasurementPacket = value.clone();
        lastMeasurementTimestampMillis = now;

        persistMeasurement(temperatureCelsius);
        return true;
    }

    private void persistMeasurement(final float temperatureCelsius) {
        try (DBHandler handler = GBApplication.acquireDB()) {
            final DaoSession session = handler.getDaoSession();
            final GenericTemperatureSampleProvider sampleProvider = new GenericTemperatureSampleProvider(
                    getDevice(),
                    session,
                    TemperatureSample.TYPE_BODY,
                    TemperatureSample.LOCATION_MOUTH
            );
            final GenericTemperatureSample sample = sampleProvider.createSample();
            sample.setTimestamp(System.currentTimeMillis());
            sample.setTemperature(temperatureCelsius);
            if (!sampleProvider.persistSamples(Collections.singletonList(sample), getContext())) {
                LOG.warn("Failed to persist DMT-4735B temperature sample");
                return;
            }

            // Inform Gadgetbridge that new activity/sample data arrived. This triggers
            // NewDataReceiver's debounced Health Connect sync when "Sync after device sync"
            // is enabled and this device is selected for Health Connect.
            GB.signalActivityDataFinish(getDevice());
            LOG.info("Persisted DMT-4735B temperature: {} C", temperatureCelsius);
        } catch (final Exception e) {
            LOG.error("Failed to persist DMT-4735B temperature sample", e);
        }
    }
}
