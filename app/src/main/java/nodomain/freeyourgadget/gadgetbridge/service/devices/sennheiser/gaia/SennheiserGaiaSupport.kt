package nodomain.freeyourgadget.gadgetbridge.service.devices.sennheiser.gaia

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.VisibleForTesting
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_ANTI_WIND
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_AUTO_ANSWER
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_BASS_BOOST
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_CALL_TRANSPARENCY
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_1
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_2
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_3
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_4
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_EQUALIZER_BAND_5
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_NOISE_CONTROL
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_SMART_PAUSE
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_TOUCH_LOCK
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventBatteryInfo
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventUpdatePreferences
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventVersionInfo
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaCallTransparency
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaEqualizerPreset
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaNoiseControl
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaTouchFunction
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaTouchGesture
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.BatteryState
import nodomain.freeyourgadget.gadgetbridge.service.AbstractHeadphoneBTBRDeviceSupport
import nodomain.freeyourgadget.gadgetbridge.service.btbr.TransactionBuilder
import nodomain.freeyourgadget.gadgetbridge.service.devices.sennheiser.gaia.SennheiserGaiaProtocol.Frame
import nodomain.freeyourgadget.gadgetbridge.util.GB
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.ArrayDeque
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Sennheiser headsets that speak GAIA version 3 under Sennheiser's vendor id, as the MOMENTUM True
 * Wireless 4 does. Taken from Bluetooth HCI snoops of the official Smart Control app; only commands
 * the app was seen to send are sent.
 *
 * Registering for a feature makes the headset report the current state of that feature and later
 * changes, including those made by touch or by another app: battery and charging, noise cancelling and
 * its modes, transparent hearing on or off, the equalizer, bass boost and the touch lock. The other
 * settings (transparency level, call transparency, smart pause, auto-answer, touch functions) are not
 * notified, so they are only read after connecting. The official app reads the state as well, and so
 * does this.
 */
class SennheiserGaiaSupport : AbstractHeadphoneBTBRDeviceSupport(LOG, 1024) {
    private val decoder = SennheiserGaiaProtocol.Decoder()
    private val handler = Handler(Looper.getMainLooper())
    private val timeoutToken = Any()
    private val equalizerToken = Any()

    // The official app waits for each response before sending the next command.
    private val queue = ArrayDeque<Request>()
    private var inFlight: Request? = null

    /** Left, right and case, in percent or [GBDevice.BATTERY_UNKNOWN]. */
    private val batteryLevels = IntArray(3) { BATTERY_UNKNOWN }

    /** Left and right. */
    private val chargingStates = IntArray(2) { CHARGING_NONE }

    /** The gain of each equalizer band in tenths of a dB, or null until it is known. Locked on itself. */
    private val equalizerGains = arrayOfNulls<Int>(SennheiserGaiaEqualizerPreset.BANDS)

    @Volatile
    private var noiseCancelling: Boolean? = null

    @Volatile
    private var transparentHearing: Boolean? = null

    /** Writes one frame to the headset, or returns false without a connection. Replaced in tests. */
    @VisibleForTesting
    internal var frameWriter: (ByteArray) -> Boolean = { frame ->
        if (isConnected) {
            val builder = createTransactionBuilder("gaia request")
            builder.write(*frame)
            builder.queue()
            true
        } else {
            false
        }
    }

    class Request(val command: Int, val payload: ByteArray = byteArrayOf()) {
        fun encode(): ByteArray = SennheiserGaiaProtocol.encode(command, payload)
    }

    init {
        addSupportedService(SennheiserGaiaProtocol.SERVICE_UUID)
    }

    override fun useAutoConnect(): Boolean = false

    override fun dispose() {
        synchronized(ConnectionMonitor) {
            handler.removeCallbacksAndMessages(null)
            super.dispose()
        }
    }

    override fun initializeDevice(builder: TransactionBuilder): TransactionBuilder {
        startSession()
        builder.setDeviceState(GBDevice.State.INITIALIZED)
        return builder
    }

    /** Forgets the state of an earlier connection and reads the headset's. */
    @VisibleForTesting
    internal fun startSession() {
        synchronized(queue) {
            handler.removeCallbacksAndMessages(null)
            queue.clear()
            inFlight = null
        }
        decoder.reset()
        batteryLevels.fill(BATTERY_UNKNOWN)
        chargingStates.fill(CHARGING_NONE)
        synchronized(equalizerGains) {
            equalizerGains.fill(null)
        }
        noiseCancelling = null
        transparentHearing = null

        connectRequests().forEach(::request)
    }

    override fun onSocketRead(data: ByteArray) {
        for (frame in decoder.decode(data)) {
            handleFrame(frame)
        }
    }

    private fun handleFrame(frame: Frame) {
        if (frame.vendor != SennheiserGaiaProtocol.VENDOR_SENNHEISER) {
            LOG.debug("Ignoring frame for vendor {}: {}", hex(frame.vendor), GB.hexdump(frame.payload))
            return
        }
        when (frame.type) {
            SennheiserGaiaProtocol.TYPE_NOTIFICATION -> handleState(frame.baseCommand, frame.payload, null)
            SennheiserGaiaProtocol.TYPE_RESPONSE, SennheiserGaiaProtocol.TYPE_ERROR -> handleReply(frame)
            else -> LOG.warn("Unexpected command {} from the headset", hex(frame.command))
        }
    }

    private fun handleReply(frame: Frame) {
        val request = synchronized(queue) {
            val current = inFlight
            if (current == null || current.command != frame.baseCommand) {
                LOG.warn("Unexpected reply {}: {}", hex(frame.command), GB.hexdump(frame.payload))
                return
            }
            inFlight = null
            handler.removeCallbacksAndMessages(timeoutToken)
            current
        }
        if (frame.type == SennheiserGaiaProtocol.TYPE_ERROR) {
            LOG.warn("Headset rejected {} with error {}", hex(request.command), GB.hexdump(frame.payload))
            readBack(request)
        } else {
            handleState(frame.baseCommand, frame.payload, request)
        }
        sendNext()
    }

    /**
     * A response and a notification of the same command carry the same payload, except for the
     * equalizer, which notifies all bands and answers one. [request] is null for a notification. A
     * response to a change carries nothing and changes nothing here, except for the equalizer's.
     */
    private fun handleState(command: Int, payload: ByteArray, request: Request?) {
        when (command) {
            CMD_GET_FIRMWARE_VERSION -> firmwareVersion(payload)?.let {
                evaluateGBDeviceEvent(GBDeviceEventVersionInfo().apply {
                    fwVersion = it
                    hwVersion = null
                })
            }

            CMD_GET_MODEL_ID -> evaluateGBDeviceEvent(GBDeviceEventVersionInfo().apply {
                fwVersion = null
                hwVersion = String(payload, Charsets.US_ASCII).trimEnd('\u0000')
            })

            CMD_GET_BATTERY_PERCENT -> {
                for (i in 0 until minOf(payload.size, batteryLevels.size)) {
                    batteryLevels[i] = batteryLevel(i, payload[i].toInt() and 0xFF)
                }
                publishBattery()
            }

            CMD_GET_CHARGING_STATUS -> {
                for (i in 0 until minOf(payload.size, chargingStates.size)) {
                    chargingStates[i] = payload[i].toInt() and 0xFF
                }
                publishBattery()
            }

            CMD_GET_NOISE_CANCELLING -> if (payload.isNotEmpty()) {
                noiseCancelling = payload[0].toInt() != 0
                publishNoiseControl()
            }

            CMD_GET_TRANSPARENT_HEARING -> if (payload.isNotEmpty()) {
                transparentHearing = payload[0].toInt() != 0
                publishNoiseControl()
            }

            CMD_GET_NOISE_CANCELLING_MODES -> antiWind(payload)?.let {
                updatePreference(PREF_SENNHEISER_GAIA_ANTI_WIND, it)
            }

            CMD_GET_TRANSPARENCY_LEVEL -> if (payload.isNotEmpty()) {
                updatePreference(PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL, transparencyStep(payload[0].toInt() and 0xFF))
            }

            CMD_GET_EQUALIZER_GAIN -> handleEqualizer(payload, request)

            // The notification that follows can come after the next change was sent, so the gain
            // is taken from the change once the headset accepts it.
            CMD_SET_EQUALIZER_GAIN -> if (request != null && request.payload.size == 2) {
                updateEqualizer(request.payload[0].toInt(), request.payload[1].toInt())
            }

            CMD_GET_BASS_BOOST -> if (payload.isNotEmpty()) {
                updatePreference(PREF_SENNHEISER_GAIA_BASS_BOOST, payload[0].toInt() != 0)
            }

            CMD_GET_SMART_PAUSE -> if (payload.isNotEmpty()) {
                updatePreference(PREF_SENNHEISER_GAIA_SMART_PAUSE, payload[0].toInt() != 0)
            }

            CMD_GET_CALL_TRANSPARENCY -> if (payload.isNotEmpty()) {
                SennheiserGaiaCallTransparency.fromCode(payload[0].toInt() and 0xFF)?.let {
                    updatePreference(PREF_SENNHEISER_GAIA_CALL_TRANSPARENCY, it.preferenceValue)
                }
            }

            CMD_GET_AUTO_ANSWER -> if (payload.isNotEmpty()) {
                updatePreference(PREF_SENNHEISER_GAIA_AUTO_ANSWER, payload[0].toInt() != 0)
            }

            CMD_GET_TOUCH_LOCK -> if (payload.isNotEmpty()) {
                updatePreference(PREF_SENNHEISER_GAIA_TOUCH_LOCK, payload[0].toInt() != 0)
            }

            CMD_GET_TOUCH_FUNCTION -> touchFunction(payload)?.let { (gesture, function) ->
                updatePreference(gesture.preferenceKey, function.preferenceValue)
            }

            CMD_GET_SOUND_MODE -> LOG.info("Sound mode {}", GB.hexdump(payload))

            else -> if (payload.isNotEmpty()) {
                LOG.debug("State {}: {}", hex(command), GB.hexdump(payload))
            }
        }
    }

    private fun updatePreference(key: String, value: Any) {
        evaluateGBDeviceEvent(GBDeviceEventUpdatePreferences(key, value))
    }

    private fun publishBattery() {
        for ((source, index) in BATTERY_INDEXES.withIndex()) {
            val level = batteryLevels[source]
            evaluateGBDeviceEvent(GBDeviceEventBatteryInfo().apply {
                batteryIndex = index
                this.level = level
                state = when {
                    level == BATTERY_UNKNOWN -> BatteryState.UNKNOWN
                    source >= chargingStates.size -> BatteryState.BATTERY_NORMAL
                    chargingStates[source] == CHARGING_ACTIVE -> BatteryState.BATTERY_CHARGING
                    chargingStates[source] == CHARGING_COMPLETE -> BatteryState.BATTERY_CHARGING_FULL
                    else -> BatteryState.BATTERY_NORMAL
                }
            })
        }
    }

    private fun publishNoiseControl() {
        val transparent = transparentHearing ?: return
        // Transparent hearing wins, so noise cancelling need not be known yet while it is on.
        val cancelling = if (transparent) false else noiseCancelling ?: return
        updatePreference(
            PREF_SENNHEISER_GAIA_NOISE_CONTROL,
            SennheiserGaiaNoiseControl.of(cancelling, transparent).preferenceValue,
        )
    }

    /** A notification carries all bands; a response the band that was asked for. */
    private fun handleEqualizer(payload: ByteArray, request: Request?) {
        if (request == null && payload.size == SennheiserGaiaEqualizerPreset.BANDS) {
            synchronized(equalizerGains) {
                payload.forEachIndexed { band, gain -> equalizerGains[band] = gain.toInt() }
            }
            scheduleEqualizerPublish()
        } else if (request != null && request.payload.isNotEmpty() && payload.isNotEmpty()) {
            updateEqualizer(request.payload[0].toInt(), payload[0].toInt())
        } else {
            LOG.warn("Unexpected equalizer state {}", GB.hexdump(payload))
        }
    }

    private fun updateEqualizer(band: Int, gain: Int) {
        if (band !in equalizerGains.indices) {
            return
        }
        synchronized(equalizerGains) {
            equalizerGains[band] = gain
        }
        scheduleEqualizerPublish()
    }

    /**
     * The headset notifies all bands after each band that changes, so a preset passes through curves
     * that are half applied, whether this or another app sends it. The equalizer is published once
     * the bands have settled and no change or read of a band is pending.
     */
    private fun scheduleEqualizerPublish() {
        val gains = synchronized(equalizerGains) {
            equalizerGains.map { it ?: return }.toIntArray()
        }
        handler.removeCallbacksAndMessages(equalizerToken)
        handler.postAtTime(
            { publishEqualizer(gains) },
            equalizerToken,
            SystemClock.uptimeMillis() + EQUALIZER_SETTLE_MILLIS,
        )
    }

    /**
     * The bands always show the headset's curve, so choosing Custom starts from it, as in the
     * official app. Custom stays while the curve is the one stored, even when it equals a preset;
     * any other curve shows the preset it equals.
     */
    private fun publishEqualizer(gains: IntArray) {
        val busy = synchronized(queue) {
            (listOfNotNull(inFlight) + queue).any {
                it.command == CMD_SET_EQUALIZER_GAIN || it.command == CMD_GET_EQUALIZER_GAIN
            }
        }
        if (busy) {
            // The reply that empties the queue publishes again.
            return
        }
        val selected = SennheiserGaiaEqualizerPreset.fromPreference(
            devicePrefs.getString(PREF_SENNHEISER_GAIA_EQUALIZER, null)
        )
        val stored = EQUALIZER_BAND_KEYS.map { devicePrefs.getInt(it, 0) }.toIntArray()
        val preset = if (selected == SennheiserGaiaEqualizerPreset.CUSTOM && gains.contentEquals(stored)) {
            SennheiserGaiaEqualizerPreset.CUSTOM
        } else {
            SennheiserGaiaEqualizerPreset.matching(gains)
        }
        val prefs = GBDeviceEventUpdatePreferences(PREF_SENNHEISER_GAIA_EQUALIZER, preset.preferenceValue)
        EQUALIZER_BAND_KEYS.forEachIndexed { band, key -> prefs.withPreference(key, gains[band]) }
        evaluateGBDeviceEvent(prefs)
    }

    override fun onSendConfiguration(config: String) {
        when (config) {
            PREF_SENNHEISER_GAIA_NOISE_CONTROL -> {
                val target = SennheiserGaiaNoiseControl.fromPreference(devicePrefs.getString(config, "")) ?: return
                // The state is updated when sending, as the next selection is planned from it.
                for (change in noiseControlRequests(noiseCancelling, transparentHearing, target)) {
                    val enabled = change.payload[0].toInt() != 0
                    when (change.command) {
                        CMD_SET_NOISE_CANCELLING -> noiseCancelling = enabled
                        CMD_SET_TRANSPARENT_HEARING -> transparentHearing = enabled
                    }
                    request(change)
                }
            }

            PREF_SENNHEISER_GAIA_ANTI_WIND -> request(antiWindRequest(devicePrefs.getBoolean(config, true)))

            PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL ->
                request(transparencyLevelRequest(devicePrefs.getInt(config, 2)))

            // Like the official app, choosing Custom sends nothing: the bands already show the curve.
            PREF_SENNHEISER_GAIA_EQUALIZER ->
                SennheiserGaiaEqualizerPreset.fromPreference(devicePrefs.getString(config, null))?.gains
                    ?.let { equalizerRequests(it).forEach(::request) }

            in EQUALIZER_BAND_KEYS -> {
                val preset = SennheiserGaiaEqualizerPreset.fromPreference(
                    devicePrefs.getString(PREF_SENNHEISER_GAIA_EQUALIZER, null)
                )
                if (preset == SennheiserGaiaEqualizerPreset.CUSTOM) {
                    request(equalizerBandRequest(EQUALIZER_BAND_KEYS.indexOf(config), devicePrefs.getInt(config, 0)))
                }
            }

            PREF_SENNHEISER_GAIA_BASS_BOOST ->
                request(switchRequest(CMD_SET_BASS_BOOST, devicePrefs.getBoolean(config, false)))

            PREF_SENNHEISER_GAIA_SMART_PAUSE ->
                request(switchRequest(CMD_SET_SMART_PAUSE, devicePrefs.getBoolean(config, true)))

            PREF_SENNHEISER_GAIA_CALL_TRANSPARENCY ->
                SennheiserGaiaCallTransparency.fromPreference(devicePrefs.getString(config, ""))?.let {
                    request(Request(CMD_SET_CALL_TRANSPARENCY, byteArrayOf(it.code.toByte())))
                }

            PREF_SENNHEISER_GAIA_AUTO_ANSWER ->
                request(switchRequest(CMD_SET_AUTO_ANSWER, devicePrefs.getBoolean(config, false)))

            PREF_SENNHEISER_GAIA_TOUCH_LOCK ->
                request(switchRequest(CMD_SET_TOUCH_LOCK, devicePrefs.getBoolean(config, false)))

            else -> {
                val gesture = SennheiserGaiaTouchGesture.fromPreferenceKey(config)
                if (gesture == null) {
                    super.onSendConfiguration(config)
                    return
                }
                SennheiserGaiaTouchFunction.fromPreference(devicePrefs.getString(config, ""))
                    ?.let { touchFunctionRequest(gesture, it) }
                    ?.let(::request)
            }
        }
    }

    /** After a change the headset rejected or did not confirm, reads back what it has instead. */
    private fun readBack(change: Request) {
        when (change.command) {
            CMD_SET_NOISE_CANCELLING -> noiseCancelling = null
            CMD_SET_TRANSPARENT_HEARING -> transparentHearing = null
        }
        readBackRequest(change)?.let(::request)
        if (change.command == CMD_GET_EQUALIZER_GAIN) {
            // A read has no read back, so publish what is known without it.
            scheduleEqualizerPublish()
        }
    }

    private fun onTimeout(request: Request) {
        synchronized(queue) {
            if (inFlight !== request) {
                return
            }
            inFlight = null
        }
        LOG.warn("No reply to {}", hex(request.command))
        readBack(request)
        sendNext()
    }

    private fun request(request: Request) {
        synchronized(queue) {
            queue.add(request)
        }
        sendNext()
    }

    private fun sendNext() {
        val next = synchronized(queue) {
            if (inFlight != null) {
                return
            }
            val request = queue.poll() ?: return
            inFlight = request
            handler.postAtTime({ onTimeout(request) }, timeoutToken, SystemClock.uptimeMillis() + REQUEST_TIMEOUT_MILLIS)
            request
        }
        if (!frameWriter(next.encode())) {
            synchronized(queue) {
                handler.removeCallbacksAndMessages(timeoutToken)
                queue.clear()
                inFlight = null
            }
        }
    }

    companion object {
        private val LOG: Logger = LoggerFactory.getLogger(SennheiserGaiaSupport::class.java)

        private const val REQUEST_TIMEOUT_MILLIS = 2000L

        /** The official app sends a preset with at most 55 ms between the notifications it causes. */
        @VisibleForTesting
        internal const val EQUALIZER_SETTLE_MILLIS = 300L
        private val BATTERY_UNKNOWN = GBDevice.BATTERY_UNKNOWN.toInt()

        const val FEATURE_BATTERY = 0x03
        const val FEATURE_EQUALIZER = 0x08
        const val FEATURE_TOUCH = 0x0B
        const val FEATURE_TRANSPARENT_HEARING = 0x0C
        const val FEATURE_NOISE_CANCELLING = 0x0D

        const val CMD_REGISTER_NOTIFICATION = 0x0007

        /** `left right case` in percent, see [batteryLevel]. */
        const val CMD_GET_BATTERY_PERCENT = 0x0603

        /** `left right`: 0 not charging, 1 charging, 2 charged. */
        const val CMD_GET_CHARGING_STATUS = 0x0602

        /** `major(2) minor(2) patch(2)`. */
        const val CMD_GET_FIRMWARE_VERSION = 0x1201
        const val CMD_GET_MODEL_ID = 0x1206

        /**
         * `mode(2)`: the earbuds were seen in 1 (equalizer) and 3. Whether the equalizer and bass boost
         * apply in modes other than 1 is not known, and how the official app switches modes was not seen.
         */
        const val CMD_GET_SOUND_MODE = 0x0804

        /** Transparency during calls (sidetone), see [SennheiserGaiaCallTransparency]. */
        const val CMD_SET_CALL_TRANSPARENCY = 0x0805
        const val CMD_GET_CALL_TRANSPARENCY = 0x0806
        const val CMD_SET_AUTO_ANSWER = 0x080A
        const val CMD_GET_AUTO_ANSWER = 0x080B
        const val CMD_SET_SMART_PAUSE = 0x080C
        const val CMD_GET_SMART_PAUSE = 0x080D

        /** `band gain`, in tenths of a dB. A notification carries the gains of all bands. */
        const val CMD_SET_EQUALIZER_GAIN = 0x1001
        const val CMD_GET_EQUALIZER_GAIN = 0x1002
        const val CMD_SET_BASS_BOOST = 0x1008
        const val CMD_GET_BASS_BOOST = 0x1009

        /** `earbud gesture function`, see [SennheiserGaiaTouchGesture] and [SennheiserGaiaTouchFunction]. */
        const val CMD_SET_TOUCH_FUNCTION = 0x1600
        const val CMD_GET_TOUCH_FUNCTION = 0x1601

        /** Disables the touch controls until the earbuds switch off. */
        const val CMD_SET_TOUCH_LOCK = 0x1606
        const val CMD_GET_TOUCH_LOCK = 0x1607

        /** The transparency level in percent; the official app offers [TRANSPARENCY_STEPS] steps. */
        const val CMD_SET_TRANSPARENCY_LEVEL = 0x1802
        const val CMD_GET_TRANSPARENCY_LEVEL = 0x1803
        const val CMD_SET_TRANSPARENT_HEARING = 0x1804
        const val CMD_GET_TRANSPARENT_HEARING = 0x1805

        /** `mode state`, read back as all modes with their states. */
        const val CMD_SET_NOISE_CANCELLING_MODE = 0x1A00
        const val CMD_GET_NOISE_CANCELLING_MODES = 0x1A01
        const val CMD_SET_NOISE_CANCELLING = 0x1A04
        const val CMD_GET_NOISE_CANCELLING = 0x1A05

        const val MODE_ANTI_WIND = 0x01

        const val TRANSPARENCY_STEPS = 5
        const val TRANSPARENCY_STEP_PERCENT = 25

        private const val CHARGING_NONE = 0
        private const val CHARGING_ACTIVE = 1
        private const val CHARGING_COMPLETE = 2

        private const val EARBUDS = 2

        /** Where left, right and case go among the device's batteries. */
        private val BATTERY_INDEXES = intArrayOf(1, 2, 0)

        private val EQUALIZER_BAND_KEYS = listOf(
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_1,
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_2,
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_3,
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_4,
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_5,
        )

        /** What the official app sends after connecting, less what this does not use. */
        fun connectRequests(): List<Request> = listOf(
            Request(CMD_GET_FIRMWARE_VERSION),
            Request(CMD_GET_MODEL_ID),
            register(FEATURE_BATTERY),
            register(FEATURE_NOISE_CANCELLING),
            register(FEATURE_TRANSPARENT_HEARING),
            register(FEATURE_TOUCH),
            register(FEATURE_EQUALIZER),
            Request(CMD_GET_BATTERY_PERCENT),
            Request(CMD_GET_CHARGING_STATUS),
            Request(CMD_GET_NOISE_CANCELLING),
            Request(CMD_GET_NOISE_CANCELLING_MODES),
            Request(CMD_GET_TRANSPARENT_HEARING),
            Request(CMD_GET_TRANSPARENCY_LEVEL),
            Request(CMD_GET_SOUND_MODE),
            Request(CMD_GET_BASS_BOOST),
            Request(CMD_GET_SMART_PAUSE),
            Request(CMD_GET_CALL_TRANSPARENCY),
            Request(CMD_GET_AUTO_ANSWER),
            Request(CMD_GET_TOUCH_LOCK),
        ) + (0 until SennheiserGaiaEqualizerPreset.BANDS).map {
            Request(CMD_GET_EQUALIZER_GAIN, byteArrayOf(it.toByte()))
        } + SennheiserGaiaTouchGesture.entries.map {
            Request(CMD_GET_TOUCH_FUNCTION, byteArrayOf(it.earbud.toByte(), it.gesture.toByte()))
        }

        private fun register(feature: Int) = Request(CMD_REGISTER_NOTIFICATION, byteArrayOf(feature.toByte()))

        /**
         * Like the official app: noise cancelling before transparent hearing, and only what changes.
         * Transparent hearing goes on top of whatever noise cancelling is; off switches both off.
         * A state that is not known yet is always sent.
         */
        fun noiseControlRequests(
            noiseCancelling: Boolean?,
            transparentHearing: Boolean?,
            target: SennheiserGaiaNoiseControl,
        ): List<Request> {
            val requests = mutableListOf<Request>()
            val wantCancelling = when (target) {
                SennheiserGaiaNoiseControl.OFF -> false
                SennheiserGaiaNoiseControl.NOISE_CANCELLING -> true
                SennheiserGaiaNoiseControl.TRANSPARENT_HEARING -> null
            }
            val wantTransparent = target == SennheiserGaiaNoiseControl.TRANSPARENT_HEARING
            if (wantCancelling != null && noiseCancelling != wantCancelling) {
                requests.add(switchRequest(CMD_SET_NOISE_CANCELLING, wantCancelling))
            }
            if (transparentHearing != wantTransparent) {
                requests.add(switchRequest(CMD_SET_TRANSPARENT_HEARING, wantTransparent))
            }
            return requests
        }

        fun antiWindRequest(enabled: Boolean): Request =
            Request(CMD_SET_NOISE_CANCELLING_MODE, byteArrayOf(MODE_ANTI_WIND.toByte(), if (enabled) 1 else 0))

        fun switchRequest(command: Int, enabled: Boolean): Request = Request(command, byteArrayOf(if (enabled) 1 else 0))

        fun transparencyLevelRequest(step: Int): Request = Request(
            CMD_SET_TRANSPARENCY_LEVEL,
            byteArrayOf((step.coerceIn(0, TRANSPARENCY_STEPS - 1) * TRANSPARENCY_STEP_PERCENT).toByte()),
        )

        fun transparencyStep(percent: Int): Int =
            (percent / TRANSPARENCY_STEP_PERCENT.toDouble()).roundToInt().coerceIn(0, TRANSPARENCY_STEPS - 1)

        /** The official app sends a preset, or the custom bands, as the gain of each band in turn. */
        fun equalizerRequests(gains: IntArray): List<Request> =
            gains.mapIndexed { band, gain -> equalizerBandRequest(band, gain) }

        fun equalizerBandRequest(band: Int, gain: Int): Request = Request(
            CMD_SET_EQUALIZER_GAIN,
            byteArrayOf(
                band.toByte(),
                gain.coerceIn(SennheiserGaiaEqualizerPreset.MIN_GAIN, SennheiserGaiaEqualizerPreset.MAX_GAIN).toByte(),
            ),
        )

        /** Null for a function the official app does not offer on that gesture. */
        fun touchFunctionRequest(gesture: SennheiserGaiaTouchGesture, function: SennheiserGaiaTouchFunction): Request? {
            if (!gesture.allows(function)) {
                LOG.warn("{} is not offered on {}", function, gesture)
                return null
            }
            return Request(
                CMD_SET_TOUCH_FUNCTION,
                byteArrayOf(gesture.earbud.toByte(), gesture.gesture.toByte(), function.code.toByte()),
            )
        }

        /** `earbud gesture function` as the headset reports it, or null for what is not known. */
        fun touchFunction(payload: ByteArray): Pair<SennheiserGaiaTouchGesture, SennheiserGaiaTouchFunction>? {
            if (payload.size < 3) {
                return null
            }
            val gesture = SennheiserGaiaTouchGesture.of(payload[0].toInt(), payload[1].toInt())
            val function = SennheiserGaiaTouchFunction.fromCode(payload[2].toInt() and 0xFF)
            if (gesture == null || function == null) {
                LOG.warn("Unknown touch function {}", GB.hexdump(payload))
                return null
            }
            return gesture to function
        }

        /** The read the official app uses for the state that [change] sets, or null for none. */
        fun readBackRequest(change: Request): Request? = when (change.command) {
            CMD_SET_NOISE_CANCELLING -> Request(CMD_GET_NOISE_CANCELLING)
            CMD_SET_TRANSPARENT_HEARING -> Request(CMD_GET_TRANSPARENT_HEARING)
            CMD_SET_NOISE_CANCELLING_MODE -> Request(CMD_GET_NOISE_CANCELLING_MODES)
            CMD_SET_TRANSPARENCY_LEVEL -> Request(CMD_GET_TRANSPARENCY_LEVEL)
            CMD_SET_EQUALIZER_GAIN -> Request(CMD_GET_EQUALIZER_GAIN, change.payload.copyOfRange(0, 1))
            CMD_SET_BASS_BOOST -> Request(CMD_GET_BASS_BOOST)
            CMD_SET_SMART_PAUSE -> Request(CMD_GET_SMART_PAUSE)
            CMD_SET_CALL_TRANSPARENCY -> Request(CMD_GET_CALL_TRANSPARENCY)
            CMD_SET_AUTO_ANSWER -> Request(CMD_GET_AUTO_ANSWER)
            CMD_SET_TOUCH_LOCK -> Request(CMD_GET_TOUCH_LOCK)
            CMD_SET_TOUCH_FUNCTION -> Request(CMD_GET_TOUCH_FUNCTION, change.payload.copyOfRange(0, 2))
            else -> null
        }

        fun firmwareVersion(payload: ByteArray): String? = if (payload.size >= 6) {
            String.format(Locale.ROOT, "%d.%d.%d", u16(payload, 0), u16(payload, 2), u16(payload, 4))
        } else {
            null
        }

        /**
         * 0xFF means not reporting, as seen when an earbud goes into the case. 0 from an earbud is taken
         * the same way, as an earbud that is really empty is off and cannot report. The case can report 0.
         */
        fun batteryLevel(source: Int, value: Int): Int = when {
            value > 100 -> BATTERY_UNKNOWN
            value == 0 && source < EARBUDS -> BATTERY_UNKNOWN
            else -> value
        }

        /**
         * The anti-wind state among the `mode state` pairs, or null if the headset has none or reports
         * a state other than off (0) or on (1). The over-ear MOMENTUM 4 also knows automatic (2), which
         * the earbuds were not seen to report and which a switch cannot show.
         */
        fun antiWind(modes: ByteArray): Boolean? {
            for (i in 0 until modes.size - 1 step 2) {
                if (modes[i].toInt() == MODE_ANTI_WIND) {
                    return when (val state = modes[i + 1].toInt() and 0xFF) {
                        0 -> false
                        1 -> true
                        else -> {
                            LOG.warn("Unknown anti-wind state {}", state)
                            null
                        }
                    }
                }
            }
            return null
        }

        private fun u16(data: ByteArray, offset: Int): Int =
            ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

        private fun hex(value: Int) = String.format("%04x", value)
    }
}
