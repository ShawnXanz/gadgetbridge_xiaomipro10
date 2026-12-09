/*  Copyright (C) 2015-2026 Alicia Hormann, Andreas Böhler, Andreas Shimokawa,
    Arjan Schrijver, Carsten Pfeiffer, Daniele Gobbetti, Davis Mosenkovs,
    Dmitriy Bogdanov, foxstidious, Ganblejs, José Rebelo, Pauli Salmenrinne,
    Petr Vaněk, Taavi Eomäe, Yoran Vulker, Thomas Kuehne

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
package nodomain.freeyourgadget.gadgetbridge.service

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

import androidx.annotation.NonNull
import androidx.annotation.Nullable
import androidx.localbroadcastmanager.content.LocalBroadcastManager

import org.slf4j.Logger
import org.slf4j.LoggerFactory

import java.util.ArrayList
import java.util.UUID

import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.appmanager.config.DynamicAppConfig
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst
import nodomain.freeyourgadget.gadgetbridge.capabilities.loyaltycards.LoyaltyCard
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEvent
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventCameraRemote
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceCoordinator
import nodomain.freeyourgadget.gadgetbridge.externalevents.CalendarReceiver
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.install.InstallItem
import nodomain.freeyourgadget.gadgetbridge.install.InstallSession
import nodomain.freeyourgadget.gadgetbridge.model.Alarm
import nodomain.freeyourgadget.gadgetbridge.model.CalendarEventSpec
import nodomain.freeyourgadget.gadgetbridge.model.CallSpec
import nodomain.freeyourgadget.gadgetbridge.model.CannedMessagesSpec
import nodomain.freeyourgadget.gadgetbridge.model.Contact
import nodomain.freeyourgadget.gadgetbridge.model.MusicSpec
import nodomain.freeyourgadget.gadgetbridge.model.MusicStateSpec
import nodomain.freeyourgadget.gadgetbridge.model.NavigationInfoSpec
import nodomain.freeyourgadget.gadgetbridge.model.NavigationRouteSpec
import nodomain.freeyourgadget.gadgetbridge.model.NotificationSpec
import nodomain.freeyourgadget.gadgetbridge.model.Reminder
import nodomain.freeyourgadget.gadgetbridge.model.WorldClock
import nodomain.freeyourgadget.gadgetbridge.model.weather.Weather
import nodomain.freeyourgadget.gadgetbridge.service.navigation.NavigationNotificationSender
import nodomain.freeyourgadget.gadgetbridge.util.GB
import nodomain.freeyourgadget.gadgetbridge.util.preferences.DevicePrefs

// TODO: support option for a single reminder notification when notifications could not be delivered?
// conditions: app was running and received notifications, but device was not connected.
// maybe need to check for "unread notifications" on device for that.

/**
 * Abstract implementation of DeviceSupport with some implementations for
 * common functionality. Still transport independent.
 */
abstract class AbstractDeviceSupport : DeviceSupport {
    private var gbDevice: GBDevice? = null
    private var context: Context? = null
    private var autoReconnect = false
    private var scanReconnect = false
    private var navigationNotificationSender: NavigationNotificationSender? = null

    companion object {
        private val LOG: Logger = LoggerFactory.getLogger(AbstractDeviceSupport::class.java)

        /// an optional [Bundle] extra of type [ByteArray] used to pass
        /// <u>small</u> transient data to [onInstallApp]
        const val BUNDLE_EXTRA_INSTALL_BYTES = "install_handler_bytes"

        /// an optional [Bundle] extra of type [String] used to pass
        /// a task name for logging to [onInstallApp]
        const val BUNDLE_EXTRA_INSTALL_TASK_NAME = "install_handler_task_name"

        const val ACTION_PAIRING_ERROR = "nodomain.freeyourgadget.gadgetbridge.service.action.pairing_error"
        const val EXTRA_PAIRING_ERROR_ADDRESS = "pairing_error_address"
        const val EXTRA_PAIRING_ERROR_MESSAGE = "pairing_error_message"
        const val EXTRA_PAIRING_ERROR_AUTH_KEY = "pairing_error_auth_key"
    }

    override fun setContext(gbDevice: GBDevice, btAdapter: BluetoothAdapter?, context: Context) {
        this.gbDevice = gbDevice
        this.context = context
    }

    override fun setContext(gbDevice: GBDevice, usbAccessory: UsbAccessory, context: Context) {
        this.gbDevice = gbDevice
        this.context = context
    }

    /**
     * Reports an error that stops the pairing process of the device. If no pairing activity received it, it is
     * displayed as a toast.
     *
     * @param isAuthKeyError true if the auth key is wrong
     */
    fun reportPairingError(message: CharSequence, isAuthKeyError: Boolean) {
        LOG.warn("Pairing error for {} (auth key error: {}): {}", gbDevice?.address, isAuthKeyError, message)
        val intent = Intent(ACTION_PAIRING_ERROR)
            .putExtra(EXTRA_PAIRING_ERROR_ADDRESS, gbDevice!!.address)
            .putExtra(EXTRA_PAIRING_ERROR_MESSAGE, message.toString())
            .putExtra(EXTRA_PAIRING_ERROR_AUTH_KEY, isAuthKeyError)
        if (!LocalBroadcastManager.getInstance(context!!).sendBroadcast(intent)) {
            GB.toast(context!!, message.toString(), Toast.LENGTH_LONG, GB.WARN)
        }
    }

    /** Default implementation just calls #connect() */
    override fun connectFirstTime(): Boolean = connect()

    override fun isConnected(): Boolean = gbDevice?.isConnected == true

    override fun isConnecting(): Boolean = gbDevice?.isConnecting == true

    /**
     * Returns true if the device is not only connected, but also initialized.
     *
     * @see GBDevice.isInitialized
     */
    protected open fun isInitialized(): Boolean = gbDevice?.isInitialized ?: false

    override fun setAutoReconnect(enable: Boolean) {
        autoReconnect = enable
    }

    override fun getAutoReconnect(): Boolean = autoReconnect

    override fun setScanReconnect(scanReconnect: Boolean) {
        this.scanReconnect = scanReconnect
    }

    override fun getScanReconnect(): Boolean = scanReconnect

    final override fun getDevice(): GBDevice = gbDevice!!

    final override fun getContext(): Context = context!!

    open fun evaluateGBDeviceEvent(deviceEvent: GBDeviceEvent) {
        LOG.debug("Evaluating event: {}", deviceEvent)
        deviceEvent.evaluate(context!!, gbDevice!!)
    }

    fun handleGBDeviceEvent(deviceEvent: GBDeviceEvent) {
        LOG.debug("Handling event: {}", deviceEvent)
        deviceEvent.evaluate(getContext(), gbDevice!!)
    }

    open val devicePrefs: DevicePrefs
        get() = GBApplication.getDevicePrefs(gbDevice!!)

    override fun customStringFilter(inputString: String): String = inputString

    // Empty functions following, leaving optional implementation up to child classes

    /**
     * If the device supports a "find phone" functionality, this method can
     * be overridden and implemented by the device support class.
     * @param start true if starting the search, false if stopping
     */
    override fun onFindPhone(start: Boolean) {}

    /**
     * If the device supports a "find device" functionality, this method can
     * be overridden and implemented by the device support class.
     * @param start true if starting the search, false if stopping
     */
    override fun onFindDevice(start: Boolean) {}

    /**
     * If the device supports a "set FM frequency" functionality, this method
     * can be overridden and implemented by the device support class.
     * @param frequency the FM frequency to set
     */
    override fun onSetFmFrequency(frequency: Float) {}

    /**
     * If the device supports a "set LED color" functionality, this method
     * can be overridden and implemented by the device support class.
     * @param color the new color, in ARGB, with alpha = 255
     */
    override fun onSetLedColor(color: Int) {}

    override fun onSendWatchAppMessage(appId: String, payload: ByteArray) {}

    /**
     * If the device can be turned off by sending a command, this method
     * can be overridden and implemented by the device support class.
     */
    override fun onPowerOff() {}

    /**
     * If the device has a functionality to set the phone volume, this method
     * can be overridden and implemented by the device support class.
     * @param volume the volume percentage (0 to 100).
     */
    override fun onSetPhoneVolume(volume: Float) {}

    /**
     * Called when the phone's interruption filter or ringer mode is changed.
     * @param ringerMode as per [android.media.AudioManager.getRingerMode]
     */
    override fun onChangePhoneSilentMode(ringerMode: Int) {}

    /**
     * If the device can receive the GPS location from the phone, this method
     * can be overridden and implemented by the device support class.
     * @param location [Location] object containing the current GPS coordinates
     */
    override fun onSetGpsLocation(location: Location) {}

    /**
     * If reminders can be set on the device, this method can be
     * overridden and implemented by the device support class.
     * @param reminders [ArrayList] containing [Reminder] instances
     */
    override fun onSetReminders(reminders: ArrayList<out Reminder>) {}

    /**
     * If loyalty cards can be set on the device, this method can be
     * overridden and implemented by the device support class.
     * @param cards [ArrayList] containing [LoyaltyCard] instances
     */
    override fun onSetLoyaltyCards(cards: ArrayList<LoyaltyCard>) {}

    /**
     * If world clocks can be configured on the device, this method can be
     * overridden and implemented by the device support class.
     * @param clocks [ArrayList] containing [WorldClock] instances
     */
    override fun onSetWorldClocks(clocks: ArrayList<out WorldClock>) {}

    /**
     * If contacts can be configured on the device, this method can be
     * overridden and implemented by the device support class.
     * @param contacts [ArrayList] containing [Contact] instances
     */
    override fun onSetContacts(contacts: ArrayList<out Contact>) {}

    /**
     * If the device can receive workout templates, this method can be overridden
     * and implemented by the device support class.
     */
    override fun onSyncWorkoutTemplate(templateId: Long) {}

    /** If the device can receive and display notifications, this method can be overridden. */
    override fun onNotification(notificationSpec: NotificationSpec) {}

    /** If notifications can be deleted from the device, this method can be overridden. */
    override fun onDeleteNotification(id: Int) {}

    /** If the time can be set on the device, this method can be overridden. */
    override fun onSetTime() {}

    /**
     * If alarms can be set on the device, this method can be overridden.
     * @param alarms [ArrayList] containing [Alarm] instances
     */
    override fun onSetAlarms(alarms: ArrayList<out Alarm>) {}

    /** If the device can receive or handle phone call details, this method can be overridden. */
    override fun onSetCallState(callSpec: CallSpec) {}

    /** If the device has a "canned messages" functionality, this method can be overridden. */
    override fun onSetCannedMessages(cannedMessagesSpec: CannedMessagesSpec) {}

    /** If the music play state can be set on the device, this method can be overridden. */
    override fun onSetMusicState(stateSpec: MusicStateSpec) {}

    /** If the music information can be shown on the device, this method can be overridden. */
    override fun onSetMusicInfo(musicSpec: MusicSpec) {}

    /**
     * If apps can be installed on the device, this method can be overridden.
     * @param uri reference to a watch app file
     * @param options a bundle of custom options
     * @see BUNDLE_EXTRA_INSTALL_BYTES
     * @see BUNDLE_EXTRA_INSTALL_TASK_NAME
     */
    override fun onInstallApp(uri: Uri, options: Bundle) {}

    override fun onInstall(session: InstallSession) {
        LOG.warn("Install sessions are not supported by {}", javaClass.simpleName)
        val reason = getContext().getString(R.string.fwapp_install_device_not_supported)
        for (item in session.items) {
            session.failed(item, reason)
        }
    }

    /** If the list of apps on the device can be retrieved, this method can be overridden. */
    override fun onAppInfoReq() {}

    /** If the device supports starting an app with a command, this method can be overridden. */
    override fun onAppStart(uuid: UUID, start: Boolean) {}

    /** If apps can be downloaded from the device, this method can be overridden. */
    override fun onAppDownload(uuid: UUID) {}

    /** If apps on the device can be deleted with a command, this method can be overridden. */
    override fun onAppDelete(uuid: UUID) {}

    /** If apps on the device can be configured, this method can be overridden. */
    override fun onAppConfiguration(appUuid: UUID, config: String, id: Int?) {}

    override fun onAppConfigRequest(appId: UUID) {}

    override fun onAppConfigSet(appId: UUID, configs: ArrayList<DynamicAppConfig>) {}

    /** If apps on the device can be reordered, this method can be overridden. */
    override fun onAppReorder(uuids: Array<UUID>) {}

    /** If recorded data can be fetched from the device, this method can be overridden. */
    override fun onFetchRecordedData(dataTypes: Int) {}

    /** If a device can be rebooted with a command, this method can be overridden. */
    override fun onReboot() {}

    /** If a device can be factory reset with a command, this method can be overridden. */
    override fun onFactoryReset() {}

    /** If the device can perform a heart rate measurement on request, this method can be overridden. */
    override fun onHeartRateTest() {}

    /** If the device can enable or disable realtime heart rate measurement, this method can be overridden. */
    override fun onEnableRealtimeHeartRateMeasurement(enable: Boolean) {}

    /** If the device can enable or disable realtime steps information, this method can be overridden. */
    override fun onEnableRealtimeSteps(enable: Boolean) {}

    /** If the device has a functionality to enable constant vibration, this method can be overridden. */
    override fun onSetConstantVibration(integer: Int) {}

    /** If the device supports taking screenshots of the screen, this method can be overridden. */
    override fun onScreenshotReq() {}

    /** If the device can enable or disable heart rate for sleep detection, this method can be overridden. */
    override fun onEnableHeartRateSleepSupport(enable: Boolean) {}

    /** If the heart rate measurement interval can be changed on the device, this method can be overridden. */
    override fun onSetHeartRateMeasurementInterval(seconds: Int) {}

    /** If calendar events can be sent to the device, this method can be overridden. */
    override fun onAddCalendarEvent(calendarEventSpec: CalendarEventSpec) {}

    /** If calendar events can be deleted from the device, this method can be overridden. */
    override fun onDeleteCalendarEvent(type: Byte, id: Long) {}

    /**
     * If configuration options can be set on the device, this method can be overridden.
     * @param config the device specific option to set on the device
     */
    override fun onSendConfiguration(config: String) {
        when (config) {
            DeviceSettingsPreferenceConst.PREF_SYNC_CALENDAR,
            DeviceSettingsPreferenceConst.PREF_SYNC_BIRTHDAYS,
            DeviceSettingsPreferenceConst.PREF_CALENDAR_SYNC_CANCELED,
            DeviceSettingsPreferenceConst.PREF_CALENDAR_SYNC_DECLINED,
            DeviceSettingsPreferenceConst.PREF_CALENDAR_SYNC_FOCUS_TIME,
            DeviceSettingsPreferenceConst.PREF_CALENDAR_SYNC_ALL_DAY,
            DeviceSettingsPreferenceConst.PREF_CALENDAR_SYNC_WORKING_LOCATION,
            DeviceSettingsPreferenceConst.PREF_CALENDAR_SYNC_COLOR_BLACKLIST,
            DeviceSettingsPreferenceConst.PREF_CALENDAR_SYNC_EVENT_REMINDERS -> CalendarReceiver.forceSync(getDevice())
        }
    }

    /** If the configuration can be retrieved from the device, this method can be overridden. */
    override fun onReadConfiguration(config: String?) {}

    /** If the device can receive weather information, this method can be overridden. */
    override fun onSendWeather() {}

    /**
     * For testing new features, this method can be overridden and implemented by the device support class.
     */
    override fun onTestNewFunction(options: Bundle?) {}

    override fun onSetNavigationInfo(navigationInfoSpec: NavigationInfoSpec) {
        if (!coordinator.supportsNavigation(getDevice())) {
            return
        }
        val sender = navigationNotificationSender
            ?: NavigationNotificationSender(this).also { navigationNotificationSender = it }
        sender.onSetNavigationInfo(navigationInfoSpec)
    }

    override fun onSetNavigationRoute(navigationRouteSpec: NavigationRouteSpec) {}

    override fun onSleepAsAndroidAction(action: String, extras: Bundle) {}

    override fun getSleepAsAndroidSender(): SleepAsAndroidSender? = null

    override fun onCameraStatusChange(event: GBDeviceEventCameraRemote.Event, filename: String?) {}

    override fun onMusicListReq() {}

    override fun onMusicOperation(operation: Int, playlistIndex: Int, playlistName: String?, musicIds: ArrayList<Int>?) {}

    override fun canReconnect(): Boolean {
        val defaultValue = true
        val prefs: DevicePrefs? = devicePrefs
        if (prefs != null) {
            return prefs.getBoolean(DeviceSettingsPreferenceConst.PREFS_DEVICE_SUPPORT_CAN_RECONNECT, defaultValue)
        }
        return defaultValue
    }

    protected open val coordinator: DeviceCoordinator
        get() = gbDevice!!.deviceCoordinator

}
