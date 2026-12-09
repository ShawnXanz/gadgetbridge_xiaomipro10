/*  Copyright (C) 2015-2026 Andreas Böhler, Arjan Schrijver, Carsten Pfeiffer,
    Daniel Dakhno, Daniele Gobbetti, Johannes Krude, JohnnySun, José Rebelo,
    Thomas Kuehne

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
package nodomain.freeyourgadget.gadgetbridge.service.btle

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.content.Context

import androidx.annotation.CallSuper
import androidx.annotation.NonNull
import androidx.annotation.Nullable

import org.slf4j.Logger

import java.io.IOException
import java.util.ArrayList
import java.util.HashMap
import java.util.HashSet
import java.util.UUID

import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREFS_DEVICE_GATT_SYNCHRONOUS_WRITES
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.service.btle.actions.CheckInitializedAction
import nodomain.freeyourgadget.gadgetbridge.service.btle.profiles.AbstractBleProfile
import nodomain.freeyourgadget.gadgetbridge.util.GB
import nodomain.freeyourgadget.gadgetbridge.util.Prefs

/**
 * Abstract base class for all devices connected through Bluetooth Low Energy (LE) aka
 * Bluetooth Smart.
 *
 * The connection to the device and all communication is made with a generic [BtLEQueue].
 * Messages to the device are encoded as [BtLEAction] or [BtLEServerAction] actions
 * that are grouped with a [Transaction] or [ServerTransaction] and sent via [BtLEQueue].
 *
 * @see TransactionBuilder
 * @see BtLEQueue
 */
abstract class AbstractBTLESingleDeviceSupport(logger: Logger?) : AbstractBTLEDeviceSupport() {
    private var mMTU = 23
    private var mQueue: BtLEQueue? = null
    private var mAvailableCharacteristics: MutableMap<UUID, BluetoothGattCharacteristic>? = null
    private val mSupportedServices: MutableSet<UUID> = HashSet(4)
    private val mSupportedServerServices: MutableSet<BluetoothGattService> = HashSet(4)
    private val logger: Logger = logger ?: throw IllegalArgumentException("logger must not be null")

    private val mSupportedProfiles: MutableList<AbstractBleProfile<*>> = ArrayList()
    private val characteristicsMonitor: Any = Any()

    /// used to guard [connect], [disconnect] and [dispose]
    @JvmField
    protected val ConnectionMonitor: Any = Any()

    private var bleApi: BleIntentApi? = null

    /// Device specific code usually should synchronize on [ConnectionMonitor].
    /// @see AbstractBTLEDeviceSupport.connect
    @CallSuper
    override fun connect(): Boolean {
        synchronized(ConnectionMonitor) {
            if (mQueue == null) {
                mQueue = BtLEQueue(getDevice(), mSupportedServerServices, this)
            }

            return mQueue!!.connect()
        }
    }

    /// Disconnects, but doesn't dispose.
    ///
    /// Device specific code usually should synchronize on [ConnectionMonitor].
    @CallSuper
    open fun disconnect() {
        synchronized(ConnectionMonitor) {
            val queue = mQueue
            if (queue != null) {
                queue.disconnect()
            }
        }
    }

    override fun onSendConfiguration(config: String) {
        super.onSendConfiguration(config)

        bleApi?.onSendConfiguration(config)
    }

    @CallSuper
    override fun setContext(gbDevice: GBDevice, btAdapter: BluetoothAdapter?, context: Context) {
        super.setContext(gbDevice, btAdapter, context)

        if (BleIntentApi.isEnabled(gbDevice)) {
            bleApi = BleIntentApi(this, 0)
            bleApi!!.handleBLEApiPrefs()
        }
    }

    /**
     * Subclasses should populate the given builder to initialize the device (if necessary). This
     * function might be called multiple times for the same support instance (eg. in the case of a
     * reconnection), and should ensure that any state is also reset as required.
     *
     * @return the same builder as passed as the argument
     */
    protected open fun initializeDevice(builder: TransactionBuilder): TransactionBuilder = builder

    /// Device specific code usually should synchronize on [ConnectionMonitor].
    /// @see AbstractBTLEDeviceSupport.dispose
    @CallSuper
    override fun dispose() {
        synchronized(ConnectionMonitor) {
            val queue = mQueue
            if (queue != null) {
                queue.dispose()
                mQueue = null
            }

            bleApi?.dispose()
        }
    }

    open fun createTransactionBuilder(taskName: String): TransactionBuilder {
        return TransactionBuilder(taskName, this, 0)
    }

    override fun isConnected(): Boolean {
        // in a multithreaded environment the queue knows
        // best about the up-to-date connection status
        return mQueue?.isConnected() == true
    }

    /**
     * Send commands like this to the device:
     *
     * `performInitialized("sms notification").write(someCharacteristic, someByteArray).queue();`
     *
     * This will asynchronously
     * - connect to the device (if necessary)
     * - initialize the device (if necessary)
     * - execute the commands collected with the returned transaction builder
     *
     * @see TransactionBuilder.queueConnected
     * @see initializeDevice
     */
    @Throws(IOException::class)
    open fun performInitialized(taskName: String): TransactionBuilder {
        if (!isConnected()) {
            logger.debug("Connecting to device for {}", taskName)
            if (!connect()) {
                throw IOException("1: Unable to connect to device: ${getDevice()}")
            }
        }
        if (!isInitialized()) {
            logger.debug("Initializing device for {}", taskName)
            // first, add a transaction that performs device initialization
            val builder = createTransactionBuilder("performInitialized")
            builder.add(CheckInitializedAction(getDevice()))
            initializeDevice(builder)
            builder.queue()
        }
        return createTransactionBuilder(taskName)
    }

    open fun createServerTransactionBuilder(taskName: String): ServerTransactionBuilder {
        return ServerTransactionBuilder(taskName)
    }

    @Throws(IOException::class)
    open fun performServer(taskName: String): ServerTransactionBuilder {
        if (!isConnected()) {
            if (!connect()) {
                throw IOException("1: Unable to connect to device: ${getDevice()}")
            }
        }
        return createServerTransactionBuilder(taskName)
    }

    open fun getQueue(): BtLEQueue? = mQueue

    protected override fun getQueue(deviceIdx: Int): BtLEQueue? {
        if (deviceIdx != 0) {
            throw IllegalArgumentException("deviceIdx is $deviceIdx")
        }
        return getQueue()
    }

    /**
     * Subclasses should call this method to add services they support.
     * Only supported services will be queried for characteristics.
     *
     * @param aSupportedService supported service uuid
     * @see getCharacteristic
     */
    final protected fun addSupportedService(aSupportedService: UUID) {
        // called in constructors -> make it final
        mSupportedServices.add(aSupportedService)
    }

    final protected fun addSupportedProfile(profile: AbstractBleProfile<*>) {
        //called in constructors -> make it final
        mSupportedProfiles.add(profile)
    }

    /**
     * Subclasses should call this method to add server services they support.
     */
    final protected fun addSupportedServerService(service: BluetoothGattService) {
        // called in constructors -> make it final
        mSupportedServerServices.add(service)
    }

    /**
     * Returns the characteristic matching the given UUID. Only characteristics
     * are returned whose service is marked as supported.
     *
     * @param uuid characteristic uuid
     * @return the characteristic for the given UUID or `null`
     * @see addSupportedService
     */
    open fun getCharacteristic(uuid: UUID?): BluetoothGattCharacteristic? {
        synchronized(characteristicsMonitor) {
            val availableCharacteristics = mAvailableCharacteristics ?: return null
            if (uuid == null) {
                return null
            }
            return availableCharacteristics[uuid]
        }
    }

    protected override fun getCharacteristic(uuid: UUID?, deviceIdx: Int): BluetoothGattCharacteristic? {
        if (deviceIdx != 0) {
            throw IllegalArgumentException("deviceIdx is $deviceIdx")
        }
        return getCharacteristic(uuid)
    }

    private fun gattServicesDiscovered(discoveredGattServices: MutableList<BluetoothGattService>?) {
        if (discoveredGattServices == null) {
            logger.warn("No gatt services discovered: null!")
            return
        }
        val supportedServices = supportedServices
        val newCharacteristics: MutableMap<UUID, BluetoothGattCharacteristic> = HashMap()

        val devicePrefs: Prefs = GBApplication.getDevicePrefs(getDevice())
        val prefs_device_gatt_synchronous_writes = devicePrefs.getBoolean(PREFS_DEVICE_GATT_SYNCHRONOUS_WRITES, false)

        for (service in discoveredGattServices) {
            bleApi?.addService(service)

            if (supportedServices.contains(service.uuid)) {
                logger.debug("discovered supported service: {}: {}", BleNamesResolver.resolveServiceName(service), service.uuid)
                val characteristics: MutableList<BluetoothGattCharacteristic>? = service.characteristics
                if (characteristics == null || characteristics.isEmpty()) {
                    logger.warn("Supported LE service {} did not return any characteristics", service.uuid)
                    continue
                }
                val intmAvailableCharacteristics = HashMap<UUID, BluetoothGattCharacteristic>(characteristics.size)
                for (characteristic in characteristics) {
                    intmAvailableCharacteristics[characteristic.uuid] = characteristic
                    logger.info("    characteristic: {}: {} ({})", BleNamesResolver.resolveCharacteristicName(characteristic), characteristic.uuid, BleNamesResolver.getCharacteristicPropertyString(characteristic.properties))

                    if (prefs_device_gatt_synchronous_writes && characteristic.writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
                        if (0 != (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE)) {
                            // if both PROPERTY_WRITE and PROPERTY_WRITE_NO_RESPONSE are set Android
                            // defaults to WRITE_TYPE_NO_RESPONSE and then calls onCharacteristicWrite
                            // when the write has been queued on the mobile but potentially not yet
                            // actually completely reached the gadget
                            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                            logger.debug("changed WriteType of characteristic {} to synchronous", characteristic.uuid)
                        }
                    }
                }
                newCharacteristics.putAll(intmAvailableCharacteristics)

                synchronized(characteristicsMonitor) {
                    mAvailableCharacteristics = newCharacteristics
                }
            } else {
                logger.debug("discovered unsupported service: {}: {}", BleNamesResolver.resolveServiceName(service), service.uuid)
            }
        }
    }

    open protected val supportedServices: MutableSet<UUID>
        get() = mSupportedServices

    /**
     * Utility method that may be used to log incoming messages when we don't know how to deal with them yet.
     */
    open fun logMessageContent(value: ByteArray?) {
        if (value != null) {
            logger.debug("RECEIVED DATA WITH LENGTH: {}: {}", value.size, GB.lazyHexdump(value))
        } else {
            logger.warn("RECEIVED DATA: (null)")
        }
    }

    // default implementations of event handler methods (gatt callbacks)
    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
        for (profile in mSupportedProfiles) {
            profile.onConnectionStateChange(gatt, status, newState)
        }
    }

    override fun onServicesDiscovered(gatt: BluetoothGatt) {
        gattServicesDiscovered(gatt.services)

        if (getDevice().state.compareTo(GBDevice.State.INITIALIZING) >= 0) {
            logger.warn("Services discovered, but device state is already " + getDevice().state + " for device: " + getDevice() + ", so ignoring")
            return
        }
        val builder = createTransactionBuilder("initializeDevice")

        initializeDevice(builder)

        // The BLE Intent API subscriptions run AFTER the device-specific init.
        // A failed GATT action aborts the remaining transaction (see
        // BtLEQueue.checkWaitingCharacteristic), and the device support sets
        // State.INITIALIZED inside initializeDevice(); with the API
        // subscriptions first, one failed CCCD write left the device stuck in
        // INITIALIZING forever ("connecting" in the UI while the watch shows
        // the link as up). In this order a failed subscription costs only that
        // characteristic's notifications, never the whole connection.
        bleApi?.initializeDevice(builder)

        if (getDevice().deviceCoordinator.supportsConnectionPriority()) {
            val lowPower = devicePrefs.connectionPriorityLowPower
            // have to explicitly request normal ("balanced") as some Android devices remember the last
            // request. Else low power would become a set once option.
            // #5054 / #5956 - However, on some devices requesting it altogether can make the connection fail
            builder.requestConnectionPriority(if (lowPower) BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER else BluetoothGatt.CONNECTION_PRIORITY_BALANCED)
        }

        builder.queue()
    }

    override fun onCharacteristicRead(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        status: Int,
    ): Boolean {
        if (status == BluetoothGatt.GATT_SUCCESS) {
            bleApi?.onCharacteristicChanged(characteristic, value)
        }

        for (profile in mSupportedProfiles) {
            if (profile.onCharacteristicRead(gatt, characteristic, value, status)) {
                return true
            }
        }
        return false
    }

    override fun onCharacteristicWrite(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        status: Int,
    ): Boolean {
        for (profile in mSupportedProfiles) {
            if (profile.onCharacteristicWrite(gatt, characteristic, status)) {
                return true
            }
        }
        return false
    }

    override fun onDescriptorRead(
        gatt: BluetoothGatt,
        descriptor: BluetoothGattDescriptor,
        status: Int,
        value: ByteArray,
    ): Boolean {
        for (profile in mSupportedProfiles) {
            if (profile.onDescriptorRead(gatt, descriptor, status, value)) {
                return true
            }
        }
        return false
    }

    override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int): Boolean {
        for (profile in mSupportedProfiles) {
            if (profile.onDescriptorWrite(gatt, descriptor, status)) {
                return true
            }
        }
        return false
    }

    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
    ): Boolean {
        bleApi?.onCharacteristicChanged(characteristic, value)

        for (profile in mSupportedProfiles) {
            if (profile.onCharacteristicChanged(gatt, characteristic, value)) {
                return true
            }
        }
        return false
    }

    override fun onReadRemoteRssi(gatt: BluetoothGatt, rssi: Int, status: Int) {
        for (profile in mSupportedProfiles) {
            profile.onReadRemoteRssi(gatt, rssi, status)
        }
    }

    @CallSuper
    override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
        if (status == BluetoothGatt.GATT_SUCCESS) {
            this.mMTU = mtu
        }
    }

    override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {}

    override fun onCharacteristicReadRequest(
        device: BluetoothDevice,
        requestId: Int,
        offset: Int,
        characteristic: BluetoothGattCharacteristic,
    ): Boolean = false

    override fun onCharacteristicWriteRequest(
        device: BluetoothDevice,
        requestId: Int,
        characteristic: BluetoothGattCharacteristic,
        preparedWrite: Boolean,
        responseNeeded: Boolean,
        offset: Int,
        value: ByteArray,
    ): Boolean = false

    override fun onDescriptorReadRequest(
        device: BluetoothDevice,
        requestId: Int,
        offset: Int,
        descriptor: BluetoothGattDescriptor,
    ): Boolean = false

    override fun onDescriptorWriteRequest(
        device: BluetoothDevice,
        requestId: Int,
        descriptor: BluetoothGattDescriptor,
        preparedWrite: Boolean,
        responseNeeded: Boolean,
        offset: Int,
        value: ByteArray,
    ): Boolean = false

    override fun onReliableWriteCompleted(gatt: BluetoothGatt, status: Int) {}

    override fun onPhyRead(gatt: BluetoothGatt, txPhy: Int, rxPhy: Int, status: Int) {}

    override fun onPhyUpdate(gatt: BluetoothGatt, txPhy: Int, rxPhy: Int, status: Int) {}

    override fun onServiceChanged(gatt: BluetoothGatt) {
        logger.warn("onServiceChanged is NOT supported by AbstractBTLESingleDeviceSupport")
    }

    /**
     * Get the current MTU, or the minimum 23 if unknown
     */
    open val MTU: Int
        get()= mMTU

    override fun getMTU(deviceIdx: Int): Int {
        if (deviceIdx != 0) {
            throw IllegalArgumentException("deviceIdx is $deviceIdx")
        }
        return MTU
    }
}
