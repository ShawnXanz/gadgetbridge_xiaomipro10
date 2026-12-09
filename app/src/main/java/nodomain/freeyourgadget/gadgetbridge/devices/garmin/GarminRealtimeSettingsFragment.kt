/*  Copyright (C) 2024-2026 José Rebelo, Johannes Krude, Thomas Kuehne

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
package nodomain.freeyourgadget.gadgetbridge.devices.garmin

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.widget.EditText
import android.widget.Toast
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.annotation.DrawableRes
import androidx.fragment.app.FragmentActivity
import androidx.preference.DialogPreference
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import nodomain.freeyourgadget.gadgetbridge.BuildConfig
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractPreferenceFragment
import nodomain.freeyourgadget.gadgetbridge.adapter.SimpleIconListAdapter
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.RunnableListIconItem
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiDataTypes
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiRealtimeSettings
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiSmartProto.Smart
import nodomain.freeyourgadget.gadgetbridge.util.GB
import nodomain.freeyourgadget.gadgetbridge.util.Prefs
import nodomain.freeyourgadget.gadgetbridge.util.StringUtils
import nodomain.freeyourgadget.gadgetbridge.util.XDatePreference
import nodomain.freeyourgadget.gadgetbridge.util.XTimePreference
import nodomain.freeyourgadget.gadgetbridge.util.kotlin.getParcelableCompat
import nodomain.freeyourgadget.gadgetbridge.util.preferences.MinMaxFloatWatcher
import nodomain.freeyourgadget.gadgetbridge.util.preferences.MinMaxTextWatcher
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.Calendar
import java.util.GregorianCalendar

class GarminRealtimeSettingsFragment : AbstractPreferenceFragment() {
    private var device: GBDevice? = null
    private var screenId = ROOT_SCREEN_ID

    private var screenDefinition: GdiRealtimeSettings.Composition? = null
    private var screenState: GdiRealtimeSettings.Settings? = null

    private val mReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent) {
            val action = intent.action
            if (action == null) {
                LOG.error("Got null action")
                return
            }

            when (action) {
                ACTION_SCREEN_DEFINITION -> {
                    val incomingScreen = try {
                        GdiRealtimeSettings.Composition.parseFrom(intent.getByteArrayExtra(EXTRA_PROTOBUF))
                    } catch (e: com.google.protobuf.InvalidProtocolBufferException) {
                        // should never happen
                        LOG.error("Failed to parse protobuf for screen definition on {}", screenId, e)
                        return
                    }
                    if (incomingScreen.compositionId != screenId) {
                        return
                    }
                    LOG.debug("Got screen definition for screenId={}", screenId)
                    screenDefinition = incomingScreen
                }

                ACTION_SCREEN_STATE -> {
                    val incomingState = try {
                        GdiRealtimeSettings.Settings.parseFrom(intent.getByteArrayExtra(EXTRA_PROTOBUF))
                    } catch (e: com.google.protobuf.InvalidProtocolBufferException) {
                        // should never happen
                        LOG.error("Failed to parse protobuf for screen state on {}", screenId, e)
                        return
                    }
                    if (incomingState.compositionId != screenId) {
                        return
                    }
                    LOG.debug("Got screen state for screenId={}", screenId)
                    screenState = incomingState
                }

                ACTION_CHANGE -> {
                    val incomingChange = try {
                        GdiRealtimeSettings.SettingsChangeResponse.parseFrom(intent.getByteArrayExtra(EXTRA_PROTOBUF))
                    } catch (e: com.google.protobuf.InvalidProtocolBufferException) {
                        // should never happen
                        LOG.error("Failed to parse protobuf for change", e)
                        return
                    }
                    if (incomingChange.updatedSettings.compositionId != screenId) {
                        return
                    }

                    if (incomingChange.isExitInstance) {
                        LOG.debug("Returning from {}", screenId)
                        requireActivity().finish()
                        return
                    }

                    LOG.debug("Got screen change for screenId={}", screenId)
                    val currentDevice = device ?: return
                    GBApplication.deviceService(currentDevice).onReadConfiguration("screenId:$screenId")
                    return
                }

                else -> {
                    LOG.error("Unknown action {}", action)
                    return
                }
            }

            reload()
        }
    }

    private fun setDevice(device: GBDevice?) {
        val args = arguments ?: Bundle()
        args.putParcelable(GBDevice.EXTRA_DEVICE, device)
        arguments = args
    }

    private fun setScreenId(screenId: Int) {
        val args = arguments ?: Bundle()
        args.putInt(EXTRA_SCREEN_ID, screenId)
        arguments = args
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val args = arguments ?: return
        device = args.getParcelableCompat(GBDevice.EXTRA_DEVICE)
        val currentDevice = device ?: return
        screenId = args.getInt(EXTRA_SCREEN_ID, ROOT_SCREEN_ID)
        if (screenId == 0) {
            return
        }

        LOG.info("Opened realtime preferences screen for {}", screenId)

        preferenceManager.setSharedPreferencesName("garmin_rt_${currentDevice.address}")
        setPreferencesFromResource(R.xml.garmin_realtime_settings, rootKey)

        val filter = IntentFilter().apply {
            addAction(ACTION_SCREEN_DEFINITION)
            addAction(ACTION_SCREEN_STATE)
            addAction(ACTION_CHANGE)
        }
        LocalBroadcastManager.getInstance(requireContext()).registerReceiver(mReceiver, filter)

        GBApplication.deviceService(currentDevice).onReadConfiguration("screenId:$screenId")
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onDestroyView() {
        LocalBroadcastManager.getInstance(requireContext()).unregisterReceiver(mReceiver)
        super.onDestroyView()
    }

    fun refreshFromDevice() {
        screenDefinition = null
        screenState = null
        reload()
        val currentDevice = device ?: return
        GBApplication.deviceService(currentDevice).onReadConfiguration("screenId:$screenId")
    }

    fun reload() {
        val currentDevice = device ?: return
        val debug = GBApplication.getDevicePrefs(currentDevice).getBoolean(PREF_DEBUG, BuildConfig.DEBUG)

        val activity = activity
        if (activity == null) {
            LOG.error("Activity is null")
            return
        }

        activity.invalidateOptionsMenu()

        val prefScreen = findPreference<PreferenceScreen>(GarminPreferences.PREF_GARMIN_REALTIME_SETTINGS)
        if (prefScreen == null) {
            LOG.error("Preference screen for {} is null", GarminPreferences.PREF_GARMIN_REALTIME_SETTINGS)
            activity.finish()
            return
        }

        val definition = screenDefinition
        val state = screenState
        if (definition == null || state == null) {
            (activity as GarminRealtimeSettingsActivity).setActionBarTitle(activity.getString(R.string.loading))

            // Disable all existing preferences while loading
            for (i in 0 until prefScreen.preferenceCount) {
                prefScreen.getPreference(i).isEnabled = false
            }
            return
        }

        prefScreen.removeAll()

        if (debug) {
            val pref = PreferenceCategory(activity)
            pref.isIconSpaceReserved = false
            pref.title = "Screen ID: $screenId"
            pref.isPersistent = false
            pref.key = "rt_pref_header_$screenId"
            prefScreen.addPreference(pref)
        }

        if (definition.hasTitle()) {
            (activity as GarminRealtimeSettingsActivity).setActionBarTitle(definition.title.text)
        }

        val stateById = mutableMapOf<Int, GdiRealtimeSettings.RowValue>()
        for (rowState in state.rowsList) {
            stateById[rowState.rowId] = rowState
        }

        for (entry in definition.rowsList) {
            val rowState = stateById[entry.rowId]
            if (!entry.hasLinkOptions() && entry.type.name == "REORDER_ITEM") {
                addReorderPreferences(activity, prefScreen, entry)
                continue
            }

            val pref = if (entry.hasLinkOptions()) {
                createLinkPreference(activity, entry, rowState)
            } else {
                createRowPreference(activity, entry, rowState, debug)
            }

            if (StringUtils.isNullOrEmpty(pref.title)
                && entry.type.name != "TEXT"
                && entry.type.name != "SPACER"
            ) {
                pref.title = if (!StringUtils.isEmpty(entry.title.text)) {
                    entry.title.text
                } else {
                    activity.getString(R.string.unknown)
                }

                if (pref is DialogPreference) {
                    pref.dialogTitle = pref.title
                }
            }

            val icon = getIcon(entry)
            if (icon != 0) {
                pref.setIcon(icon)
            } else {
                pref.isIconSpaceReserved = false
            }

            if (rowState != null && !StringUtils.isEmpty(rowState.doubleLabelSettings.subtext.text)) {
                pref.summary = rowState.doubleLabelSettings.subtext.text.replace("%", "%%")
            }

            if (rowState != null && rowState.hasViewState()) {
                when (rowState.viewState.name) {
                    "HIDDEN" -> pref.isVisible = false
                    "DISABLED" -> pref.isEnabled = false
                    else -> LOG.warn("Unknown state value {}", rowState.viewState)
                }
            }

            if (!isSupported(entry)) {
                pref.isEnabled = false
                if (StringUtils.isNullOrEmpty(pref.summary)) {
                    pref.setSummary(R.string.unsupported)
                } else {
                    pref.summary = activity.getString(R.string.menuitem_unsupported, pref.summary)
                }
            }

            if (debug) {
                val sb = StringBuilder()
                pref.summary?.takeIf { it.isNotEmpty() }?.let { sb.append(it).append("\n") }
                sb.append("id=").append(entry.rowId)
                sb.append(", type=").append(entry.type)

                if (icon == 0 && entry.hasIcon()) {
                    sb.append(", icon=").append(entry.icon)
                }

                if (entry.hasLinkOptions()) {
                    sb.append(", targetType=").append(entry.linkOptions.linkType)
                    if (entry.linkOptions.hasDestPage()) {
                        sb.append(", targetActivity=").append(entry.linkOptions.destPage)
                    }
                }

                pref.summaryProvider = object : Preference.SummaryProvider<Preference> {
                    override fun provideSummary(preference: Preference): CharSequence = sb.toString()
                }
            }

            pref.isPersistent = false
            pref.key = "rt_pref_${screenId}_${entry.rowId}"
            prefScreen.addPreference(pref)
        }

        var previousWasVisible = false
        var lastSeenCategory: PreferenceCategory? = null
        for (i in prefScreen.preferenceCount - 1 downTo 0) {
            val pref = prefScreen.getPreference(i)
            if (pref is PreferenceCategory) {
                lastSeenCategory = pref
                if (!previousWasVisible) {
                    lastSeenCategory.isVisible = false
                }
                previousWasVisible = false
            } else {
                previousWasVisible = previousWasVisible || pref.isVisible
            }
        }

        if (!previousWasVisible) {
            lastSeenCategory?.isVisible = false
        }
    }

    fun populateMenu(menu: Menu) {
        val definition = screenDefinition ?: return
        val currentDevice = device ?: return
        val debug = GBApplication.getDevicePrefs(currentDevice).getBoolean(PREF_DEBUG, BuildConfig.DEBUG)

        for (menuEntry in definition.menuItemsList) {
            val menuItem = menu.add(Menu.NONE, Menu.NONE, Menu.NONE, menuEntry.title.text)
            menuItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)

            var supported = true
            if (menuEntry.hasLinkOptions()) {
                when (menuEntry.linkOptions.linkType.name) {
                    "INTERNAL", "INTERNAL_REINSTANTIATE" -> menuItem.setOnMenuItemClickListener {
                        val newIntent = Intent(requireContext(), GarminRealtimeSettingsActivity::class.java)
                        newIntent.putExtra(GBDevice.EXTRA_DEVICE, currentDevice)
                        newIntent.putExtra(
                            GarminRealtimeSettingsActivity.EXTRA_SCREEN_ID,
                            menuEntry.linkOptions.destCompositionId,
                        )
                        requireActivity().startActivityForResult(newIntent, 0)
                        true
                    }

                    else -> {
                        LOG.info("unknown menu target type {}", menuEntry.linkOptions.linkType)
                        supported = false
                    }
                }
            } else {
                LOG.info("Menu entry {} has no target", menuEntry.title.text)
                supported = false
            }

            if (!supported) {
                menuItem.isEnabled = false
                menuItem.isVisible = debug
            }
        }
    }

    private fun isSupported(entry: GdiRealtimeSettings.CompositionRow): Boolean {
        if (!entry.hasLinkOptions()) {
            return entry.type.name in setOf(
                "TEXT",
                "HEADER",
                "SPACER",
                "TOGGLE",
                "SINGLE_LABEL",
                "DOUBLE_LABEL",
                "SINGLE_LABEL_WITH_ACTION_ICON",
                "ACTION",
                "DEVICE_VIEW",
                "FEATURE_SETUP",
                "FIND_MY_DEVICE",
                "PREFERRED_ACTIVITY_TRACKER",
                "HELP_AND_INFO",
                "AVAILABLE_ACCESSORIES",
                "REORDER_ITEM",
                "EDIT_TEXT",
            )
        }

        val linkOptions = entry.linkOptions
        return when (linkOptions.linkType.name) {
            "INTERNAL", "INTERNAL_REINSTANTIATE", "SELECTION", "TOD_PICKER",
            "INTEGER_PICKER", "FLOAT_PICKER", "TIME_PICKER", "DEVICE_ONLY",
            "DATE_PICKER", "CIQ_LINK", "HEIGHT_PICKER" -> true

            "EXTERNAL" -> linkOptions.destPage.name in setOf(
                "GARMIN_PAY_SETUP",
                "TEXT_RESPONSE_SETUP",
                "MUSIC_PROVIDERS",
                "SOLAR_INTENSITY",
                "ECG_SETUP",
                "ECG_FEATURE",
            )

            else -> false
        }
    }

    private fun createLinkPreference(
        activity: FragmentActivity,
        entry: GdiRealtimeSettings.CompositionRow,
        state: GdiRealtimeSettings.RowValue?,
    ): Preference {
        val linkOptions = entry.linkOptions
        return when (linkOptions.linkType.name) {
            "INTERNAL", "INTERNAL_REINSTANTIATE" -> Preference(activity).apply {
                setOnPreferenceClickListener {
                    val newIntent = Intent(requireContext(), GarminRealtimeSettingsActivity::class.java)
                    newIntent.putExtra(GBDevice.EXTRA_DEVICE, requireNotNull(device))
                    newIntent.putExtra(
                        GarminRealtimeSettingsActivity.EXTRA_SCREEN_ID,
                        linkOptions.destCompositionId,
                    )
                    activity.startActivityForResult(newIntent, 0)
                    true
                }
            }

            "SELECTION" -> ListPreference(activity).apply {
                var header: String? = null
                val labels = ArrayList<CharSequence>()
                val keys = ArrayList<CharSequence>()
                var optionIndex = 0
                for (option in linkOptions.selectionOptions.rowsList) {
                    if (option.hasType() && option.type.name == "HEADER") {
                        header = option.title.text
                    } else if (option.hasType() && option.type.name == "SPACER") {
                        // skip
                    } else {
                        var label = option.title.text
                        if (header != null) {
                            label = "$header / $label"
                        }
                        labels.add(label)
                        keys.add(optionIndex.toString())
                    }
                    optionIndex++
                }
                entries = labels.toTypedArray()
                entryValues = keys.toTypedArray()

                val summary = requireNotNull(state).doubleLabelSettings
                if (summary.hasSelectionSettings()) {
                    val summaryList = summary.selectionSettings
                    if (summaryList.hasSelectedIndex()) {
                        val key = summaryList.selectedIndex.toString()
                        if (keys.contains(key)) {
                            value = key
                        }
                    }
                }

                setOnPreferenceChangeListener { preference, newValue ->
                    if (newValue == null) {
                        LOG.error("Failed to find selection index for <null>")
                        return@setOnPreferenceChangeListener false
                    }

                    val newValueIdx = try {
                        newValue.toString().toInt()
                    } catch (e: NumberFormatException) {
                        LOG.error("Failed to find selection index for {}", newValue, e)
                        return@setOnPreferenceChangeListener false
                    }

                    preference.isEnabled = false
                    sendChangeRequest(
                        GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                            .setCompositionId(screenId)
                            .setRowId(entry.rowId)
                            .setSelectionChange(
                                GdiRealtimeSettings.SelectionChange.newBuilder()
                                    .setNewSelectedIndex(newValueIdx),
                            ),
                    )
                    true
                }
            }

            "TOD_PICKER" -> XTimePreference(activity, null).apply {
                val pickerSettings = requireNotNull(state).doubleLabelSettings.todPickerSettings
                setValue(pickerSettings.seconds / 3600, (pickerSettings.seconds % 3600) / 60)
                if (pickerSettings.hasTimeFormat()) {
                    when (pickerSettings.timeFormat.name) {
                        "TWELVE_HOUR" -> setFormat(XTimePreference.Format.FORMAT_12H)
                        "TWENTY_FOUR_HOUR" -> setFormat(XTimePreference.Format.FORMAT_24H)
                    }
                }
                summary = requireNotNull(state).doubleLabelSettings.datePickerSettings.formattedValue.text
                setOnPreferenceChangeListener { preference, newValue ->
                    val pieces = newValue.toString().split(":")
                    val hour = pieces[0].toInt()
                    val minute = pieces[1].toInt()

                    preference.isEnabled = false
                    sendChangeRequest(
                        GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                            .setCompositionId(screenId)
                            .setRowId(entry.rowId)
                            .setTodPickerChange(
                                GdiRealtimeSettings.TODPickerChange.newBuilder()
                                    .setNewSeconds(hour * 3600 + minute * 60),
                            ),
                    )
                    true
                }
            }

            "INTEGER_PICKER" -> IntegerPicker(entry, screenId).createPreference(activity, requireNotNull(state))
            "FLOAT_PICKER" -> FloatPicker(entry, screenId).createPreference(activity, requireNotNull(state))
            "TIME_PICKER" -> DurationPicker(entry, screenId).createPreference(activity, requireNotNull(state))
            "EXTERNAL" -> {
                val supported = linkOptions.destPage.name in setOf(
                    "GARMIN_PAY_SETUP",
                    "TEXT_RESPONSE_SETUP",
                    "MUSIC_PROVIDERS",
                    "SOLAR_INTENSITY",
                    "ECG_SETUP",
                    "ECG_FEATURE",
                )
                if (supported) {
                    Preference(activity).apply {
                        isVisible = GBApplication.getDevicePrefs(requireNotNull(device))
                            .getBoolean(PREF_DEBUG, BuildConfig.DEBUG)
                        isEnabled = false
                    }
                } else {
                    LOG.info("unknown activity {}", linkOptions.destPage)
                    Preference(activity)
                }
            }

            "DEVICE_ONLY" -> Preference(activity).apply {
                isVisible = GBApplication.getDevicePrefs(requireNotNull(device))
                    .getBoolean(PREF_DEBUG, BuildConfig.DEBUG)
                isEnabled = false
            }

            "DATE_PICKER" -> XDatePreference(activity, null).apply {
                val pickerSettings = requireNotNull(state).doubleLabelSettings.datePickerSettings
                setValue(
                    pickerSettings.selectedDate.year,
                    pickerSettings.selectedDate.month,
                    pickerSettings.selectedDate.day,
                )
                if (pickerSettings.hasMinimumDate()) {
                    val calendar: Calendar = GregorianCalendar.getInstance()
                    calendar.set(
                        pickerSettings.minimumDate.year,
                        pickerSettings.minimumDate.month - 1,
                        pickerSettings.minimumDate.day,
                    )
                    setMinDate(calendar.timeInMillis)
                }
                if (pickerSettings.hasMaximumDate()) {
                    val calendar: Calendar = GregorianCalendar.getInstance()
                    calendar.set(
                        pickerSettings.maximumDate.year,
                        pickerSettings.maximumDate.month - 1,
                        pickerSettings.maximumDate.day,
                    )
                    setMaxDate(calendar.timeInMillis)
                }
                summary = pickerSettings.formattedValue.text
                setOnPreferenceChangeListener { preference, newValue ->
                    val pieces = newValue.toString().split("-")
                    val year = pieces[0].toInt()
                    val month = pieces[1].toInt()
                    val day = pieces[2].toInt()

                    preference.isEnabled = false
                    sendChangeRequest(
                        GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                            .setCompositionId(screenId)
                            .setRowId(entry.rowId)
                            .setDatePickerChange(
                                GdiRealtimeSettings.DatePickerChange.newBuilder()
                                    .setNewDate(
                                        GdiRealtimeSettings.Date.newBuilder()
                                            .setYear(year)
                                            .setMonth(month)
                                            .setDay(day),
                                    ),
                            ),
                    )
                    true
                }
            }

            "CIQ_LINK" -> Preference(activity).apply {
                isVisible = GBApplication.getDevicePrefs(requireNotNull(device))
                    .getBoolean(PREF_DEBUG, BuildConfig.DEBUG)
                isEnabled = false
            }

            "HEIGHT_PICKER" -> EditTextPreference(activity).apply {
                val pickerSettings = requireNotNull(state).doubleLabelSettings.heightPickerSettings
                text = pickerSettings.heightValue.toString()
                summary = pickerSettings.formattedValue.text
                if (pickerSettings.measurementUnit == GdiDataTypes.MeasurementUnit.METRIC) {
                    setDialogTitle(R.string.activity_prefs_height_cm)
                    setTitle(R.string.activity_prefs_height_cm)
                } else {
                    setDialogTitle(R.string.activity_prefs_height_inches)
                    setTitle(R.string.activity_prefs_height_inches)
                }
                setOnBindEditTextListener { editText ->
                    editText.inputType = InputType.TYPE_CLASS_NUMBER
                    editText.addTextChangedListener(MinMaxTextWatcher(editText, 0, 300))
                    editText.setSelection(editText.text.length)
                }
                setOnPreferenceChangeListener { preference, newValue ->
                    val newValueInt = newValue.toString().toInt()
                    preference.isEnabled = false
                    sendChangeRequest(
                        GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                            .setCompositionId(screenId)
                            .setRowId(entry.rowId)
                            .setHeightPickerValueChange(
                                GdiRealtimeSettings.HeightPickerValueChange.newBuilder()
                                    .setHeightValue(newValueInt)
                                    .setMeasurementUnit(pickerSettings.measurementUnit),
                            ),
                    )
                    true
                }
            }

            else -> {
                LOG.info("unknown setting type {}", linkOptions.linkType)
                Preference(activity)
            }
        }
    }

    private fun createRowPreference(
        activity: FragmentActivity,
        entry: GdiRealtimeSettings.CompositionRow,
        state: GdiRealtimeSettings.RowValue?,
        debug: Boolean,
    ): Preference {
        return when (entry.type.name) {
            "TEXT" -> Preference(activity).apply { summary = entry.title.text }
            "HEADER" -> PreferenceCategory(activity)
            "SPACER" -> PreferenceCategory(activity).apply { title = "" }
            "TOGGLE" -> SwitchPreferenceCompat(activity).apply {
                setLayoutResource(R.layout.preference_checkbox)
                val toggleSettings = requireNotNull(state).toggleSettings
                isChecked = toggleSettings.toggleValue
                summary = toggleSettings.subtext.text
                setOnPreferenceChangeListener { preference, newValue ->
                    preference.isEnabled = false
                    sendChangeRequest(
                        GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                            .setCompositionId(screenId)
                            .setRowId(entry.rowId)
                            .setToggleChange(
                                GdiRealtimeSettings.ToggleChange.newBuilder()
                                    .setNewToggleValue(newValue as Boolean),
                            ),
                    )
                    true
                }
            }

            "SINGLE_LABEL", "DOUBLE_LABEL" -> Preference(activity)
            "SINGLE_LABEL_WITH_ACTION_ICON", "ACTION" -> Preference(activity).apply {
                setOnPreferenceClickListener { preference ->
                    preference.isEnabled = false
                    sendChangeRequest(
                        GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                            .setCompositionId(screenId)
                            .setRowId(entry.rowId),
                    )
                    true
                }
            }

            "DEVICE_VIEW", "FEATURE_SETUP", "FIND_MY_DEVICE", "PREFERRED_ACTIVITY_TRACKER",
            "HELP_AND_INFO", "AVAILABLE_ACCESSORIES" -> Preference(activity).apply {
                isVisible = debug
                isEnabled = false
            }

            "EDIT_TEXT" -> EditTextPreference(activity).apply {
                setOnBindEditTextListener { editText ->
                    val editTextOptions = entry.editTextOptions
                    if (editTextOptions.hasEditTextProperties()
                        && editTextOptions.editTextProperties.hasMaximumCodePointLength()
                    ) {
                        editText.setFilters(
                            arrayOf(InputFilter.LengthFilter(editTextOptions.editTextProperties.maximumCodePointLength)),
                        )
                    }
                    editText.setSelection(editText.text.length)
                }
                setOnPreferenceChangeListener { preference, newValue ->
                    if (StringUtils.isNullOrEmpty(newValue.toString())) {
                        return@setOnPreferenceChangeListener true
                    }
                    preference.isEnabled = false
                    sendChangeRequest(
                        GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                            .setCompositionId(screenId)
                            .setRowId(entry.rowId)
                            .setEditTextValueChange(
                                GdiRealtimeSettings.EditTextValueChange.newBuilder()
                                    .setNewEditTextValue(newValue.toString()),
                            ),
                    )
                    true
                }
            }

            else -> {
                LOG.info("unknown row type {}", entry.type)
                Preference(activity)
            }
        }
    }

    private fun addReorderPreferences(
        activity: FragmentActivity,
        prefScreen: PreferenceScreen,
        entry: GdiRealtimeSettings.CompositionRow,
    ) {
        val listItems = entry.reorderListOptions.listItemsList
        for ((i, sortEntry) in listItems.withIndex()) {
            val sortPref = Preference(activity)
            val sortableOptions = ArrayList<RunnableListIconItem>(3)
            if (i > 0) {
                sortableOptions.add(
                    RunnableListIconItem(activity.getString(R.string.widget_move_up), R.drawable.ic_arrow_upward) {
                        sortPref.isEnabled = false
                        sendChangeRequest(
                            GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                                .setCompositionId(screenId)
                                .setRowId(sortEntry.rowId)
                                .setReorderableItemChange(
                                    GdiRealtimeSettings.ReorderableItemChange.newBuilder()
                                        .setNewListPosition(i - 1),
                                ),
                        )
                    },
                )
            }
            if (i < listItems.size - 1) {
                sortableOptions.add(
                    RunnableListIconItem(activity.getString(R.string.widget_move_down), R.drawable.ic_arrow_downward) {
                        sortPref.isEnabled = false
                        sendChangeRequest(
                            GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                                .setCompositionId(screenId)
                                .setRowId(sortEntry.rowId)
                                .setReorderableItemChange(
                                    GdiRealtimeSettings.ReorderableItemChange.newBuilder()
                                        .setNewListPosition(i + 1),
                                ),
                        )
                    },
                )
            }
            sortableOptions.add(
                RunnableListIconItem(activity.getString(R.string.appmananger_app_delete), R.drawable.ic_delete) {
                    sortPref.isEnabled = false
                    sendChangeRequest(
                        GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                            .setCompositionId(screenId)
                            .setRowId(sortEntry.rowId)
                            .setReorderableItemChange(
                                GdiRealtimeSettings.ReorderableItemChange.newBuilder().setIsDelete(true),
                            ),
                    )
                },
            )

            val sortOptionsAdapter = SimpleIconListAdapter(activity, sortableOptions)
            sortPref.title = sortEntry.title.text
            sortPref.isPersistent = false
            sortPref.isIconSpaceReserved = false
            sortPref.key = "rt_pref_${screenId}_${entry.rowId}__${sortEntry.rowId}"
            sortPref.setOnPreferenceClickListener {
                MaterialAlertDialogBuilder(activity)
                    .setTitle(sortPref.title)
                    .setAdapter(sortOptionsAdapter) { _, j -> sortableOptions[j].action.run() }
                    .setNegativeButton(android.R.string.cancel, null)
                    .create()
                    .show()
                true
            }
            prefScreen.addPreference(sortPref)
        }
    }

    private inner class IntegerPicker(
        private val integerEntry: GdiRealtimeSettings.CompositionRow,
        private val integerScreenId: Int,
    ) : EditTextPreference.OnBindEditTextListener, Preference.OnPreferenceChangeListener {
        override fun onBindEditText(editText: EditText) {
            editText.inputType = InputType.TYPE_CLASS_NUMBER
            var minValue = Int.MIN_VALUE
            var maxValue = Int.MAX_VALUE
            if (integerEntry.linkOptions.integerPickerOptions.hasMinimum()) {
                minValue = integerEntry.linkOptions.integerPickerOptions.minimum
            }
            if (integerEntry.linkOptions.integerPickerOptions.hasMaximum()) {
                maxValue = integerEntry.linkOptions.integerPickerOptions.maximum
            }
            editText.addTextChangedListener(MinMaxTextWatcher(editText, minValue, maxValue))
            editText.setSelection(editText.text.length)
        }

        override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean {
            val newValueInt = newValue.toString().toInt()
            preference.isEnabled = false
            sendChangeRequest(
                GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                    .setCompositionId(integerScreenId)
                    .setRowId(integerEntry.rowId)
                    .setIntegerPickerChange(
                        GdiRealtimeSettings.IntegerPickerChange.newBuilder()
                            .setNewIntegerValue(newValueInt),
                    ),
            )
            return true
        }

        fun createPreference(activity: FragmentActivity, state: GdiRealtimeSettings.RowValue): Preference {
            val preference = EditTextPreference(activity)
            val summaryValue = state.doubleLabelSettings.integerPickerSettings
            preference.text = summaryValue.integerValue.toString()
            preference.summary = summaryValue.formattedValue.text
            preference.setOnBindEditTextListener(this)
            preference.setOnPreferenceChangeListener(this)
            return preference
        }
    }

    private inner class DurationPicker(
        private val durationEntry: GdiRealtimeSettings.CompositionRow,
        private val durationScreenId: Int,
    ) : EditTextPreference.OnBindEditTextListener, Preference.OnPreferenceChangeListener {
        override fun onBindEditText(editText: EditText) {
            editText.inputType = InputType.TYPE_CLASS_NUMBER
            var minValue = 0
            var maxValue = Int.MAX_VALUE
            if (durationEntry.linkOptions.timePickerOptions.hasMinTimeSeconds()) {
                minValue = durationEntry.linkOptions.timePickerOptions.minTimeSeconds
            }
            if (durationEntry.linkOptions.timePickerOptions.hasMaxTimeSeconds()) {
                maxValue = durationEntry.linkOptions.timePickerOptions.maxTimeSeconds
            }
            editText.addTextChangedListener(MinMaxTextWatcher(editText, minValue, maxValue))
            editText.setSelection(editText.text.length)
        }

        override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean {
            val newSeconds = newValue.toString().toInt()
            preference.isEnabled = false
            sendChangeRequest(
                GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                    .setCompositionId(durationScreenId)
                    .setRowId(durationEntry.rowId)
                    .setTimePickerChange(
                        GdiRealtimeSettings.TimePickerChange.newBuilder()
                            .setNewSeconds(newSeconds),
                    ),
            )
            return true
        }

        fun createPreference(activity: FragmentActivity, state: GdiRealtimeSettings.RowValue): Preference {
            val preference = EditTextPreference(activity)
            val summaryValue = state.doubleLabelSettings.timePickerSettings
            preference.text = summaryValue.seconds.toString()
            preference.summary = summaryValue.formattedValue.text
            preference.setOnBindEditTextListener(this)
            preference.setOnPreferenceChangeListener(this)
            return preference
        }
    }

    private inner class FloatPicker(
        private val floatEntry: GdiRealtimeSettings.CompositionRow,
        private val floatScreenId: Int,
    ) : EditTextPreference.OnBindEditTextListener, Preference.OnPreferenceChangeListener {
        override fun onBindEditText(editText: EditText) {
            editText.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            var minValue = Float.MIN_VALUE
            var maxValue = Float.MAX_VALUE
            if (floatEntry.linkOptions.floatPickerOptions.hasMinimum()) {
                minValue = floatEntry.linkOptions.floatPickerOptions.minimum
            }
            if (floatEntry.linkOptions.floatPickerOptions.hasMaximum()) {
                maxValue = floatEntry.linkOptions.floatPickerOptions.maximum
            }
            editText.addTextChangedListener(MinMaxFloatWatcher(editText, minValue, maxValue))
            editText.setSelection(editText.text.length)
        }

        override fun onPreferenceChange(preference: Preference, newValue: Any): Boolean {
            val newFloat = newValue.toString().toFloat()
            preference.isEnabled = false
            sendChangeRequest(
                GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
                    .setCompositionId(floatScreenId)
                    .setRowId(floatEntry.rowId)
                    .setFloatPickerChange(
                        GdiRealtimeSettings.FloatPickerChange.newBuilder()
                            .setNewFloatValue(newFloat),
                    ),
            )
            return true
        }

        fun createPreference(activity: FragmentActivity, state: GdiRealtimeSettings.RowValue): EditTextPreference {
            val preference = EditTextPreference(activity)
            val summaryValue = state.doubleLabelSettings.floatPickerSettings
            preference.text = summaryValue.floatValue.toString()
            preference.summary = summaryValue.formattedValue.text
            preference.setOnBindEditTextListener(this)
            preference.setOnPreferenceChangeListener(this)
            return preference
        }
    }

    @DrawableRes
    private fun getIcon(entry: GdiRealtimeSettings.CompositionRow): Int {
        if (!entry.hasIcon()) {
            return 0
        }

        return when (entry.icon.name) {
            "GARMIN_PAY" -> R.drawable.ic_credit_card
            "TEXT_RESPONSES" -> R.drawable.ic_reply
            "WATCH_FACE" -> R.drawable.ic_access_time
            "WIDGETS" -> R.drawable.ic_widgets
            "CONTROLS" -> R.drawable.ic_menu
            "ACTIVITIES_AND_APPS" -> R.drawable.ic_activity_unknown_small
            "SHORTCUT" -> R.drawable.ic_shortcut
            "NOTIFICATIONS_AND_ALERTS" -> R.drawable.ic_notifications
            "WRIST_HR" -> R.drawable.ic_heartrate
            "ALARMS" -> R.drawable.ic_access_alarms
            "SENSORS_AND_ACCESSORIES", "WATCH_SENSORS" -> R.drawable.ic_sensor_calibration
            "ACCESSORIES", "CONNECTIVITY" -> R.drawable.ic_bluetooth_searching
            "MAP" -> R.drawable.ic_map
            "MUSIC" -> R.drawable.ic_music_note
            "PHONE" -> R.drawable.ic_phone
            "AUDIO_PROMPTS", "SOUND_AND_VIB" -> R.drawable.ic_volume_up
            "DISPLAY_AND_BRIGHTNESS" -> R.drawable.ic_wb_sunny
            "FOCUS_MODES" -> R.drawable.ic_focus
            "USER_PROFILE" -> R.drawable.ic_person
            "SAFETY" -> R.drawable.ic_emergency
            "ACTIVITY_TRACKING" -> R.drawable.ic_activity_unknown_small
            "NAVIGATION" -> R.drawable.ic_navigation
            "POWER_SETTINGS" -> R.drawable.ic_battery
            "SYSTEM_SETTINGS" -> R.drawable.ic_settings
            "SOLAR_OPTIONS" -> R.drawable.ic_wb_sunny
            "APPEARANCE" -> R.drawable.ic_paint
            "HEALTH_AND_WELLNESS" -> R.drawable.ic_health
            "ACCESSIBILITY" -> R.drawable.ic_accessibility_new
            "ADD_ACTION" -> R.drawable.ic_add_gray
            "DELETE_ACTION" -> R.drawable.ic_remove
            "INREACH_TRACKING" -> R.drawable.ic_share_location
            "INREACH_REMOTE" -> R.drawable.ic_settings_remote
            "SOUND_SETTINGS" -> R.drawable.ic_notifications_active
            "DISPLAY" -> R.drawable.ic_device_display
            else -> {
                LOG.info("no icon mapping found for: {}", entry.icon)
                0
            }
        }
    }

    private fun sendChangeRequest(changeRequest: GdiRealtimeSettings.SettingsChangeRequest.Builder) {
        screenDefinition = null
        screenState = null
        val smart = Smart.newBuilder()
            .setRealtimeSettingsService(
                GdiRealtimeSettings.RealtimeSettingsService.newBuilder()
                    .setSettingsChangeRequest(changeRequest),
            )
            .build()
        val currentDevice = device ?: return
        GBApplication.deviceService(currentDevice).onSendConfiguration("protobuf:${GB.hexdump(smart.toByteArray())}")
    }

    fun toggleDebug() {
        val currentDevice = device ?: return
        val prefs: Prefs = GBApplication.getDevicePrefs(currentDevice)
        prefs.preferences.edit()
            .putBoolean(PREF_DEBUG, !prefs.getBoolean(PREF_DEBUG, BuildConfig.DEBUG))
            .apply()

        reload()
    }

    fun shareDebug() {
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = "text/plain"

        val sb = StringBuilder()
        sb.append("screenId: ").append(screenId)
        sb.append("\n")

        sb.append("settingsScreen: ")
        sb.append(screenDefinition?.let { GB.hexdump(it.toByteArray()) } ?: "null")
        sb.append("\n")

        sb.append("settingsState: ")
        sb.append(screenState?.let { GB.hexdump(it.toByteArray()) } ?: "null")
        sb.append("\n")

        intent.putExtra(Intent.EXTRA_SUBJECT, "Garmin Settings Screen $screenId")
        intent.putExtra(Intent.EXTRA_TEXT, sb.toString())

        try {
            startActivity(Intent.createChooser(intent, "Share debug info"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "Failed to share text", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private val LOG: Logger = LoggerFactory.getLogger(GarminRealtimeSettingsFragment::class.java)

        const val EXTRA_SCREEN_ID = "screenId"
        const val PREF_DEBUG = "garmin_rt_debug_mode"
        const val ROOT_SCREEN_ID: Int = GdiRealtimeSettings.WellKnownCompositionId.DEVICE_SETTINGS_HOME_VALUE

        const val EXTRA_PROTOBUF = "protobuf"
        const val ACTION_SCREEN_DEFINITION = "nodomain.freeyourgadget.gadgetbridge.garmin.realtime_settings.screen_definition"
        const val ACTION_SCREEN_STATE = "nodomain.freeyourgadget.gadgetbridge.garmin.realtime_settings.screen_state"
        const val ACTION_CHANGE = "nodomain.freeyourgadget.gadgetbridge.garmin.realtime_settings.change"

        @JvmStatic
        fun newInstance(device: GBDevice?, screenId: Int): GarminRealtimeSettingsFragment {
            return GarminRealtimeSettingsFragment().apply {
                setDevice(device)
                setScreenId(screenId)
            }
        }
    }
}