package nodomain.freeyourgadget.gadgetbridge.service.devices.sennheiser.gaia

import android.bluetooth.BluetoothAdapter
import nodomain.freeyourgadget.gadgetbridge.GBApplication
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
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaCallTransparency
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaEqualizerPreset
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaNoiseControl
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaTouchFunction
import nodomain.freeyourgadget.gadgetbridge.devices.sennheiser.SennheiserGaiaTouchGesture
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.BatteryState
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import nodomain.freeyourgadget.gadgetbridge.util.GB
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * Frames taken from a Bluetooth HCI snoop of the official app talking to a MOMENTUM True Wireless 4,
 * unless marked as made up.
 */
class SennheiserGaiaSupportTest : TestBase() {
    private lateinit var device: GBDevice
    private lateinit var support: SennheiserGaiaSupport
    private val sent = mutableListOf<String>()

    @Before
    fun setUpSupport() {
        device = GBDevice(ADDRESS, "MOMENTUM TW 4", null, null, DeviceType.SENNHEISER_MOMENTUM_TRUE_WIRELESS_4)
        support = SennheiserGaiaSupport()
        support.setContext(device, BluetoothAdapter.getDefaultAdapter(), context)
        support.frameWriter = { frame ->
            sent.add(hex(frame))
            true
        }
    }

    @After
    fun disposeSupport() {
        support.dispose()
    }

    private fun receive(vararg frames: String) {
        support.onSocketRead(GB.hexStringToByteArray(frames.joinToString("")))
    }

    private fun select(control: SennheiserGaiaNoiseControl) {
        prefs.edit().putString(PREF_SENNHEISER_GAIA_NOISE_CONTROL, control.preferenceValue).commit()
        support.onSendConfiguration(PREF_SENNHEISER_GAIA_NOISE_CONTROL)
    }

    private val prefs get() = GBApplication.getDeviceSpecificSharedPrefs(ADDRESS)

    @Test
    fun connectsLikeTheOfficialApp() {
        assertEquals(
            listOf(
                "ff03000004951201",
                "ff03000004951206",
                "ff0300010495000703",
                "ff030001049500070d",
                "ff030001049500070c",
                "ff030001049500070b",
                "ff0300010495000708",
                "ff03000004950603",
                "ff03000004950602",
                "ff03000004951a05",
                "ff03000004951a01",
                "ff03000004951805",
                "ff03000004951803",
                "ff03000004950804",
                "ff03000004951009",
                "ff0300000495080d",
                "ff03000004950806",
                "ff0300000495080b",
                "ff03000004951607",
                "ff0300010495100200",
                "ff0300010495100201",
                "ff0300010495100202",
                "ff0300010495100203",
                "ff0300010495100204",
                "ff030002049516010101",
                "ff030002049516010102",
                "ff030002049516010103",
                "ff030002049516010104",
                "ff030002049516010001",
                "ff030002049516010002",
                "ff030002049516010003",
                "ff030002049516010004",
            ),
            SennheiserGaiaSupport.connectRequests().map { hex(it.encode()) },
        )
    }

    @Test
    fun changesNoiseControlLikeTheOfficialApp() {
        fun plan(noiseCancelling: Boolean?, transparentHearing: Boolean?, target: SennheiserGaiaNoiseControl) =
            SennheiserGaiaSupport.noiseControlRequests(noiseCancelling, transparentHearing, target).map { hex(it.encode()) }

        assertEquals(listOf("ff0300010495180401"), plan(true, false, SennheiserGaiaNoiseControl.TRANSPARENT_HEARING))
        assertEquals(
            listOf("ff03000104951a0400", "ff0300010495180400"),
            plan(true, true, SennheiserGaiaNoiseControl.OFF),
        )
        assertEquals(listOf("ff03000104951a0401"), plan(false, false, SennheiserGaiaNoiseControl.NOISE_CANCELLING))
        assertEquals(emptyList<String>(), plan(true, false, SennheiserGaiaNoiseControl.NOISE_CANCELLING))
        assertEquals(
            listOf("ff03000104951a0400", "ff0300010495180400"),
            plan(null, null, SennheiserGaiaNoiseControl.OFF),
        )
    }

    @Test
    fun switchesAntiWindLikeTheOfficialApp() {
        assertEquals("ff03000204951a000100", hex(SennheiserGaiaSupport.antiWindRequest(false).encode()))
        assertEquals("ff03000204951a000101", hex(SennheiserGaiaSupport.antiWindRequest(true).encode()))
    }

    @Test
    fun setsTheOtherSettingsLikeTheOfficialApp() {
        fun hex(request: SennheiserGaiaSupport.Request?) = request?.let { hex(it.encode()) }

        // Rock, as the official app sends it.
        assertEquals(
            listOf("ff0300020495100100e7", "ff030002049510010105", "ff030002049510010219", "ff0300020495100103fb", "ff0300020495100104dd"),
            SennheiserGaiaSupport.equalizerRequests(SennheiserGaiaEqualizerPreset.ROCK.gains!!).map { hex(it) },
        )
        assertEquals("ff03000204951001003c", hex(SennheiserGaiaSupport.equalizerBandRequest(0, 60)))
        assertEquals("ff0300020495100104c4", hex(SennheiserGaiaSupport.equalizerBandRequest(4, -60)))
        assertEquals("ff0300010495100801", hex(SennheiserGaiaSupport.switchRequest(SennheiserGaiaSupport.CMD_SET_BASS_BOOST, true)))
        assertEquals(
            listOf("ff0300010495180200", "ff0300010495180219", "ff0300010495180232", "ff030001049518024b", "ff0300010495180264"),
            (0 until SennheiserGaiaSupport.TRANSPARENCY_STEPS).map { hex(SennheiserGaiaSupport.transparencyLevelRequest(it)) },
        )
        assertEquals("ff0300010495080c00", hex(SennheiserGaiaSupport.switchRequest(SennheiserGaiaSupport.CMD_SET_SMART_PAUSE, false)))
        assertEquals("ff0300010495080a01", hex(SennheiserGaiaSupport.switchRequest(SennheiserGaiaSupport.CMD_SET_AUTO_ANSWER, true)))
        assertEquals("ff0300010495160601", hex(SennheiserGaiaSupport.switchRequest(SennheiserGaiaSupport.CMD_SET_TOUCH_LOCK, true)))
        assertEquals(
            "ff0300030495160000030d",
            hex(SennheiserGaiaSupport.touchFunctionRequest(SennheiserGaiaTouchGesture.RIGHT_TRIPLE_TAP, SennheiserGaiaTouchFunction.DISABLE_CONTROLS)),
        )
        assertEquals(
            "ff03000304951600010405",
            hex(SennheiserGaiaSupport.touchFunctionRequest(SennheiserGaiaTouchGesture.LEFT_TAP_AND_HOLD, SennheiserGaiaTouchFunction.VOLUME_DOWN)),
        )
        // The official app only offers the volume on tap and hold.
        assertNull(SennheiserGaiaSupport.touchFunctionRequest(SennheiserGaiaTouchGesture.RIGHT_TRIPLE_TAP, SennheiserGaiaTouchFunction.VOLUME_UP))
        // Not captured on tap and hold, but offered there by the official app.
        assertEquals(
            "ff03000304951600000407",
            hex(SennheiserGaiaSupport.touchFunctionRequest(SennheiserGaiaTouchGesture.RIGHT_TAP_AND_HOLD, SennheiserGaiaTouchFunction.VOICE_ASSISTANT)),
        )
        // The official app does not offer play/pause or the tracks on tap and hold.
        assertNull(SennheiserGaiaSupport.touchFunctionRequest(SennheiserGaiaTouchGesture.LEFT_TAP_AND_HOLD, SennheiserGaiaTouchFunction.PLAY_PAUSE))
        assertNull(SennheiserGaiaSupport.touchFunctionRequest(SennheiserGaiaTouchGesture.RIGHT_TAP_AND_HOLD, SennheiserGaiaTouchFunction.NEXT_TRACK))
    }

    @Test
    fun offersTheTouchFunctionsOfTheOfficialApp() {
        val taps = listOf(
            SennheiserGaiaTouchFunction.NONE,
            SennheiserGaiaTouchFunction.PLAY_PAUSE,
            SennheiserGaiaTouchFunction.PREVIOUS_TRACK,
            SennheiserGaiaTouchFunction.NEXT_TRACK,
            SennheiserGaiaTouchFunction.VOICE_ASSISTANT,
            SennheiserGaiaTouchFunction.NOISE_CANCELLING,
            SennheiserGaiaTouchFunction.TRANSPARENT_HEARING,
            SennheiserGaiaTouchFunction.DISABLE_CONTROLS,
        )
        val hold = listOf(
            SennheiserGaiaTouchFunction.NONE,
            SennheiserGaiaTouchFunction.VOICE_ASSISTANT,
            SennheiserGaiaTouchFunction.NOISE_CANCELLING,
            SennheiserGaiaTouchFunction.TRANSPARENT_HEARING,
            SennheiserGaiaTouchFunction.DISABLE_CONTROLS,
            SennheiserGaiaTouchFunction.VOLUME_UP,
            SennheiserGaiaTouchFunction.VOLUME_DOWN,
        )
        for (gesture in SennheiserGaiaTouchGesture.entries) {
            assertEquals(gesture.name, if (gesture.isHold) hold else taps, SennheiserGaiaTouchFunction.entries.filter(gesture::allows))
            assertTrue(gesture.name, gesture.allows(gesture.defaultFunction))
        }
    }

    @Test
    fun sendsEachSettingWhenChanged() {
        fun change(key: String, value: Any): List<String> {
            sent.clear()
            when (value) {
                is Boolean -> prefs.edit().putBoolean(key, value).commit()
                is Int -> prefs.edit().putInt(key, value).commit()
                else -> prefs.edit().putString(key, value.toString()).commit()
            }
            support.onSendConfiguration(key)
            val frames = sent.toList()
            // Release the queue with an empty response, as the earbuds give to a change.
            frames.firstOrNull()?.let { receive(reply(it)) }
            return frames
        }

        assertEquals(listOf("ff030001049518024b"), change(PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL, 3))
        assertEquals(listOf("ff0300010495100801"), change(PREF_SENNHEISER_GAIA_BASS_BOOST, true))
        assertEquals(listOf("ff0300010495080c00"), change(PREF_SENNHEISER_GAIA_SMART_PAUSE, false))
        assertEquals(listOf("ff0300010495080a01"), change(PREF_SENNHEISER_GAIA_AUTO_ANSWER, true))
        assertEquals(listOf("ff0300010495080502"), change(PREF_SENNHEISER_GAIA_CALL_TRANSPARENCY, "medium"))
        assertEquals(listOf("ff0300010495160601"), change(PREF_SENNHEISER_GAIA_TOUCH_LOCK, true))
        assertEquals(
            listOf("ff0300030495160000030d"),
            change(SennheiserGaiaTouchGesture.RIGHT_TRIPLE_TAP.preferenceKey, "disable_controls"),
        )
        assertEquals(emptyList<String>(), change(SennheiserGaiaTouchGesture.RIGHT_TRIPLE_TAP.preferenceKey, "volume_up"))
        assertEquals(emptyList<String>(), change(SennheiserGaiaTouchGesture.RIGHT_TAP_AND_HOLD.preferenceKey, "play_pause"))
        // A band is only sent while Custom is chosen.
        prefs.edit().putString(PREF_SENNHEISER_GAIA_EQUALIZER, "rock").commit()
        assertEquals(emptyList<String>(), change(PREF_SENNHEISER_GAIA_EQUALIZER_BAND_1, 10))
        prefs.edit().putString(PREF_SENNHEISER_GAIA_EQUALIZER, "custom").commit()
        assertEquals(listOf("ff030002049510010114"), change(PREF_SENNHEISER_GAIA_EQUALIZER_BAND_2, 20))
    }

    @Test
    fun readsBackWhatEachChangeSets() {
        fun readBack(change: SennheiserGaiaSupport.Request?) =
            SennheiserGaiaSupport.readBackRequest(change!!)?.let { hex(it.encode()) }

        assertEquals("ff0300010495100204", readBack(SennheiserGaiaSupport.equalizerBandRequest(4, -60)))
        assertEquals("ff03000004951803", readBack(SennheiserGaiaSupport.transparencyLevelRequest(3)))
        assertEquals(
            "ff030002049516010003",
            readBack(SennheiserGaiaSupport.touchFunctionRequest(SennheiserGaiaTouchGesture.RIGHT_TRIPLE_TAP, SennheiserGaiaTouchFunction.NONE)),
        )
        assertNull(SennheiserGaiaSupport.readBackRequest(SennheiserGaiaSupport.Request(SennheiserGaiaSupport.CMD_GET_BASS_BOOST)))
    }

    /** The earbuds at [gains], as Gadgetbridge has published them. */
    private fun startAt(gains: String) {
        receive(frame(0x1082, gains))
        settle()
    }

    private fun settle() {
        ShadowLooper.idleMainLooper(SennheiserGaiaSupport.EQUALIZER_SETTLE_MILLIS, TimeUnit.MILLISECONDS)
    }

    private val equalizer get() = prefs.getString(PREF_SENNHEISER_GAIA_EQUALIZER, null)

    private val bands get() = EQUALIZER_BAND_KEYS.map { prefs.getInt(it, Int.MIN_VALUE) }

    private fun choose(preset: SennheiserGaiaEqualizerPreset) {
        prefs.edit().putString(PREF_SENNHEISER_GAIA_EQUALIZER, preset.preferenceValue).commit()
        support.onSendConfiguration(PREF_SENNHEISER_GAIA_EQUALIZER)
    }

    @Test
    fun appliesAPresetWithoutShowingTheCurvesInBetween() {
        startAt("0000000000")
        assertEquals("neutral", equalizer)
        choose(SennheiserGaiaEqualizerPreset.ROCK)
        // Capture 3, 21:20:51.313-.544: each band's notification comes after its response, sometimes
        // after the next band was sent.
        for (step in listOf(
            frame(0x1101), frame(0x1082, "e700000000"),
            frame(0x1101), frame(0x1082, "e705000000"),
            frame(0x1101), frame(0x1082, "e705190000"),
            frame(0x1101), frame(0x1082, "e70519fb00"),
        )) {
            receive(step)
            settle()
            assertEquals("rock", equalizer)
            assertEquals(listOf(0, 0, 0, 0, 0), bands)
        }
        receive(frame(0x1101), frame(0x1082, "e70519fbdd"))
        settle()
        assertEquals(
            listOf("ff0300020495100100e7", "ff030002049510010105", "ff030002049510010219", "ff0300020495100103fb", "ff0300020495100104dd"),
            sent,
        )
        assertEquals("rock", equalizer)
        assertEquals(listOf(-25, 5, 25, -5, -35), bands)
    }

    @Test
    fun appliesAPresetWhenTheLastNotificationComesFirst() {
        startAt("0000000000")
        choose(SennheiserGaiaEqualizerPreset.ROCK)
        receive(frame(0x1101), frame(0x1101), frame(0x1101), frame(0x1101))
        // Made up: the last band's notification before its response.
        receive(frame(0x1082, "e70519fbdd"))
        settle()
        assertEquals(listOf(0, 0, 0, 0, 0), bands)
        receive(frame(0x1101))
        settle()
        assertEquals("rock", equalizer)
        assertEquals(listOf(-25, 5, 25, -5, -35), bands)
    }

    @Test
    fun showsAPresetAnotherAppSendsOnce() {
        startAt("1ef6ec000a")
        assertEquals("dance", equalizer)
        // Capture 3, 21:21:09.404-.567: the official app switching from Dance to Hip-Hop.
        for (gains in listOf("19f6ec000a", "190fec000a", "190ff1000a", "190ff1f10a", "190ff1f1f1")) {
            receive(frame(0x1082, gains))
            ShadowLooper.idleMainLooper(40, TimeUnit.MILLISECONDS)
            assertEquals("dance", equalizer)
        }
        settle()
        assertEquals("hip_hop", equalizer)
        assertEquals(emptyList<String>(), sent)
    }

    @Test
    fun choosingCustomStartsFromTheCurveOfTheEarbuds() {
        startAt("0000000000")
        choose(SennheiserGaiaEqualizerPreset.CUSTOM)
        settle()
        assertEquals(emptyList<String>(), sent)
        assertEquals("custom", equalizer)
        assertEquals(listOf(0, 0, 0, 0, 0), bands)
        // The earbuds report the same curve again, for instance after reconnecting.
        startAt("0000000000")
        assertEquals("custom", equalizer)
    }

    @Test
    fun customStaysWhenTheBandsMakeAPreset() {
        startAt("0a00000000")
        assertEquals("custom", equalizer)
        prefs.edit().putInt(PREF_SENNHEISER_GAIA_EQUALIZER_BAND_1, 0).commit()
        support.onSendConfiguration(PREF_SENNHEISER_GAIA_EQUALIZER_BAND_1)
        assertEquals(listOf("ff030002049510010000"), sent)
        receive(frame(0x1101), frame(0x1082, "0000000000"))
        settle()
        assertEquals("custom", equalizer)
        assertEquals(listOf(0, 0, 0, 0, 0), bands)
    }

    @Test
    fun customGivesWayToAPresetFromElsewhere() {
        startAt("3c1e00e2c4")
        assertEquals("custom", equalizer)
        startAt("e70519fbdd")
        assertEquals("rock", equalizer)
        assertEquals(listOf(-25, 5, 25, -5, -35), bands)
    }

    @Test
    fun recognisesAPresetAmongTheBands() {
        startAt("ddf1000f05")
        assertEquals("classical", equalizer)
        startAt("3c1e00e2c4")
        assertEquals("custom", equalizer)
        assertEquals(listOf(60, 30, 0, -30, -60), bands)
    }

    @Test
    fun readsBackABandTheEarbudsDoNotConfirm() {
        startAt("3c1e00e2c4")
        prefs.edit().putInt(PREF_SENNHEISER_GAIA_EQUALIZER_BAND_5, -50).commit()
        support.onSendConfiguration(PREF_SENNHEISER_GAIA_EQUALIZER_BAND_5)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertEquals(listOf("ff0300020495100104ce", "ff0300010495100204"), sent)
        receive(frame(0x1102, "c4"))
        settle()
        assertEquals(listOf(60, 30, 0, -30, -60), bands)
        assertEquals("custom", equalizer)
    }

    @Test
    fun readsBackATouchFunctionTheEarbudsDoNotConfirm() {
        prefs.edit().putString(SennheiserGaiaTouchGesture.LEFT_TAP_AND_HOLD.preferenceKey, "none").commit()
        support.onSendConfiguration(SennheiserGaiaTouchGesture.LEFT_TAP_AND_HOLD.preferenceKey)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertEquals(listOf("ff03000304951600010400", "ff030002049516010104"), sent)
        receive(frame(0x1701, "010405"))
        assertEquals("volume_down", prefs.getString(SennheiserGaiaTouchGesture.LEFT_TAP_AND_HOLD.preferenceKey, null))
    }

    @Test
    fun readsTheStateAfterConnecting() {
        // Capture 3, the official app's replies from 21:18:31 on, in the order this asks.
        val replies = listOf(
            frame(0x1301, "000500060003"),
            frame(0x1306, "4d54573420477261706869746500"),
            frame(0x0107), frame(0x0682, "0000"), frame(0x0683, "505064"),
            frame(0x0107), frame(0x1a85, "01"), frame(0x1a81, "010102000300"),
            frame(0x0107), frame(0x1885, "01"),
            frame(0x0107), frame(0x1687, "00"),
            frame(0x0107), frame(0x1082, "3c1e00e2c4"),
            frame(0x0703, "505064"),
            frame(0x0702, "0000"),
            frame(0x1b05, "01"),
            frame(0x1b01, "010102000300"),
            frame(0x1905, "01"),
            frame(0x1903, "4b"),
            frame(0x0904, "0001"),
            frame(0x1109, "00"),
            frame(0x090d, "01"),
            frame(0x0906, "03"),
            frame(0x090b, "00"),
            frame(0x1707, "00"),
            frame(0x1102, "3c"), frame(0x1102, "1e"), frame(0x1102, "00"), frame(0x1102, "e2"), frame(0x1102, "c4"),
            frame(0x1701, "010106"), frame(0x1701, "010203"), frame(0x1701, "010309"), frame(0x1701, "010405"),
            frame(0x1701, "000106"), frame(0x1701, "000207"), frame(0x1701, "00030d"), frame(0x1701, "000404"),
        )
        val lastRead = replies.indexOf(frame(0x1102, "c4"))
        support.startSession()
        for ((i, reply) in replies.withIndex()) {
            receive(reply)
            settle()
            if (i < lastRead) {
                // The equalizer waits for its reads.
                assertNull(equalizer)
            }
        }
        settle()
        assertEquals(SennheiserGaiaSupport.connectRequests().map { hex(it.encode()) }, sent)
        assertEquals("custom", equalizer)
        assertEquals(listOf(60, 30, 0, -30, -60), bands)
        assertEquals("transparent_hearing", prefs.getString(PREF_SENNHEISER_GAIA_NOISE_CONTROL, null))
        assertTrue(prefs.getBoolean(PREF_SENNHEISER_GAIA_ANTI_WIND, false))
        assertEquals(3, prefs.getInt(PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL, 0))
        assertFalse(prefs.getBoolean(PREF_SENNHEISER_GAIA_BASS_BOOST, true))
        assertTrue(prefs.getBoolean(PREF_SENNHEISER_GAIA_SMART_PAUSE, false))
        assertEquals("high", prefs.getString(PREF_SENNHEISER_GAIA_CALL_TRANSPARENCY, null))
        assertFalse(prefs.getBoolean(PREF_SENNHEISER_GAIA_AUTO_ANSWER, true))
        assertFalse(prefs.getBoolean(PREF_SENNHEISER_GAIA_TOUCH_LOCK, true))
        assertEquals("previous_track", prefs.getString(SennheiserGaiaTouchGesture.LEFT_DOUBLE_TAP.preferenceKey, null))
        assertEquals("disable_controls", prefs.getString(SennheiserGaiaTouchGesture.RIGHT_TRIPLE_TAP.preferenceKey, null))
        assertEquals("volume_up", prefs.getString(SennheiserGaiaTouchGesture.RIGHT_TAP_AND_HOLD.preferenceKey, null))
        assertEquals(80, device.getBatteryLevel(LEFT))
        assertEquals("5.6.3", device.firmwareVersion)
    }

    @Test
    fun readsTheTouchControls() {
        assertEquals(
            SennheiserGaiaTouchGesture.LEFT_SINGLE_TAP to SennheiserGaiaTouchFunction.TRANSPARENT_HEARING,
            SennheiserGaiaSupport.touchFunction(GB.hexStringToByteArray("010106")),
        )
        assertEquals(
            SennheiserGaiaTouchGesture.RIGHT_TRIPLE_TAP to SennheiserGaiaTouchFunction.DISABLE_CONTROLS,
            SennheiserGaiaSupport.touchFunction(GB.hexStringToByteArray("00030d")),
        )
        // Made up: a function the official app does not offer.
        assertNull(SennheiserGaiaSupport.touchFunction(GB.hexStringToByteArray("000308")))
        receive("ff0300010495168701")
        assertTrue(prefs.getBoolean(PREF_SENNHEISER_GAIA_TOUCH_LOCK, false))
    }

    @Test
    fun readsTheOtherSettings() {
        assertEquals(2, SennheiserGaiaSupport.transparencyStep(0x32))
        assertEquals(3, SennheiserGaiaSupport.transparencyStep(0x4b))
        assertEquals(SennheiserGaiaCallTransparency.HIGH, SennheiserGaiaCallTransparency.fromCode(3))
        // The earbuds do not notify the transparency level, so it is read back when a change times out.
        prefs.edit().putInt(PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL, 1).commit()
        support.onSendConfiguration(PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertEquals(listOf("ff0300010495180219", "ff03000004951803"), sent)
        receive(frame(0x1903, "4b"))
        assertEquals(3, prefs.getInt(PREF_SENNHEISER_GAIA_TRANSPARENCY_LEVEL, 0))
    }

    @Test
    fun readsTheFirmwareVersion() {
        assertEquals("5.6.3", SennheiserGaiaSupport.firmwareVersion(GB.hexStringToByteArray("000500060003")))
    }

    @Test
    fun waitsForEachReplyBeforeSendingTheNextChange() {
        receive("ff03000104951a8501", "ff0300010495188501")
        select(SennheiserGaiaNoiseControl.OFF)
        assertEquals(listOf("ff03000104951a0400"), sent)
        receive("ff03000004951b04")
        assertEquals(listOf("ff03000104951a0400", "ff0300010495180400"), sent)
    }

    @Test
    fun readsBackAChangeTheHeadsetRejects() {
        receive("ff03000104951a8501", "ff0300010495188500")
        select(SennheiserGaiaNoiseControl.TRANSPARENT_HEARING)
        // Made up: an error reply to 1804.
        receive("ff0300010495198405")
        assertEquals(listOf("ff0300010495180401", "ff03000004951805"), sent)
        receive("ff0300010495190500")
        assertEquals("noise_cancelling", prefs.getString(PREF_SENNHEISER_GAIA_NOISE_CONTROL, null))
    }

    @Test
    fun readsBackAChangeTheHeadsetDoesNotConfirm() {
        prefs.edit().putBoolean(PREF_SENNHEISER_GAIA_ANTI_WIND, false).commit()
        support.onSendConfiguration(PREF_SENNHEISER_GAIA_ANTI_WIND)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertEquals(listOf("ff03000204951a000100", "ff03000004951a01"), sent)
    }

    @Test
    fun aReplyToAnotherCommandDoesNotReleaseTheNextChange() {
        select(SennheiserGaiaNoiseControl.NOISE_CANCELLING)
        assertEquals(listOf("ff03000104951a0401"), sent)
        receive("ff03000004951904")
        assertEquals(listOf("ff03000104951a0401"), sent)
        receive("ff03000004951b04")
        assertEquals(listOf("ff03000104951a0401", "ff0300010495180400"), sent)
    }

    @Test
    fun reportsEachEarbudAndTheCase() {
        receive("ff03000304950683505064", "ff030002049506820100")
        assertEquals(100, device.getBatteryLevel(CASE))
        assertEquals(BatteryState.BATTERY_NORMAL, device.getBatteryState(CASE))
        assertEquals(80, device.getBatteryLevel(LEFT))
        assertEquals(BatteryState.BATTERY_CHARGING, device.getBatteryState(LEFT))
        assertEquals(80, device.getBatteryLevel(RIGHT))
        assertEquals(BatteryState.BATTERY_NORMAL, device.getBatteryState(RIGHT))
    }

    @Test
    fun anEarbudThatDoesNotReportIsUnknown() {
        receive("ff03000304950683505064", "ff03000304950683ff5064")
        assertEquals(GBDevice.BATTERY_UNKNOWN.toInt(), device.getBatteryLevel(LEFT))
        assertEquals(BatteryState.UNKNOWN, device.getBatteryState(LEFT))
        assertEquals(80, device.getBatteryLevel(RIGHT))
    }

    @Test
    fun anEarbudAtZeroIsUnknownButTheCaseIsEmpty() {
        // Made up from the frame above, with 0 for the left earbud and the case.
        receive("ff03000304950683005000")
        assertEquals(GBDevice.BATTERY_UNKNOWN.toInt(), device.getBatteryLevel(LEFT))
        assertEquals(0, device.getBatteryLevel(CASE))
    }

    @Test
    fun transparentHearingWinsOverNoiseCancelling() {
        receive("ff03000104951a8501", "ff0300010495188501")
        assertEquals("transparent_hearing", prefs.getString(PREF_SENNHEISER_GAIA_NOISE_CONTROL, null))
        receive("ff0300010495188500")
        assertEquals("noise_cancelling", prefs.getString(PREF_SENNHEISER_GAIA_NOISE_CONTROL, null))
        receive("ff03000104951a8500")
        assertEquals("off", prefs.getString(PREF_SENNHEISER_GAIA_NOISE_CONTROL, null))
    }

    @Test
    fun waitsForBothSwitchesBeforeReportingNoiseControl() {
        receive("ff03000104951a8500")
        assertNull(prefs.getString(PREF_SENNHEISER_GAIA_NOISE_CONTROL, null))
    }

    @Test
    fun readsAntiWindFromTheNoiseCancellingModes() {
        receive("ff03000604951a81010002000300")
        assertFalse(prefs.getBoolean(PREF_SENNHEISER_GAIA_ANTI_WIND, true))
        receive("ff03000604951a81010102000300")
        assertTrue(prefs.getBoolean(PREF_SENNHEISER_GAIA_ANTI_WIND, false))
    }

    @Test
    fun findsAntiWindAmongTheModes() {
        assertEquals(true, SennheiserGaiaSupport.antiWind(GB.hexStringToByteArray("020003000101")))
        assertNull(SennheiserGaiaSupport.antiWind(GB.hexStringToByteArray("02000300")))
        assertNull(SennheiserGaiaSupport.antiWind(GB.hexStringToByteArray("01")))
        // The over-ear MOMENTUM 4's automatic anti-wind, not seen on the earbuds.
        assertNull(SennheiserGaiaSupport.antiWind(GB.hexStringToByteArray("010202000300")))
    }

    private companion object {
        const val ADDRESS = "00:11:22:33:44:88"
        const val CASE = 0
        const val LEFT = 1
        const val RIGHT = 2

        val EQUALIZER_BAND_KEYS = listOf(
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_1,
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_2,
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_3,
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_4,
            PREF_SENNHEISER_GAIA_EQUALIZER_BAND_5,
        )

        fun hex(bytes: ByteArray): String = bytes.joinToString("") { String.format("%02x", it) }

        /** A frame from the earbuds as they send it to Gadgetbridge: GAIA version 3. */
        fun frame(command: Int, payload: String = ""): String =
            String.format("ff0300%02x0495%04x%s", payload.length / 2, command, payload)

        /** The empty response to a change, given as the frame that was sent. */
        fun reply(change: String): String = frame(change.substring(12, 16).toInt(16) or 0x0100)
    }
}
