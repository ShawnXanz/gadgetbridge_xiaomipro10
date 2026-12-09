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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.core.app.ShareCompat
import androidx.fragment.app.FragmentActivity
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.preference.DialogPreference
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import nodomain.freeyourgadget.gadgetbridge.BuildConfig
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractPreferenceFragment
import nodomain.freeyourgadget.gadgetbridge.adapter.SimpleIconListAdapter
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.DeviceService
import nodomain.freeyourgadget.gadgetbridge.model.RunnableListIconItem
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiDataTypes
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiRealtimeSettings
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiRealtimeSettings.Icon
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiRealtimeSettings.LinkOptions.ExternalLinkDestination
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiRealtimeSettings.LinkOptions.LinkType
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiRealtimeSettings.RowType
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiRealtimeSettings.RowValue.ViewState
import nodomain.freeyourgadget.gadgetbridge.proto.garmin.GdiSmartProto.Smart
import nodomain.freeyourgadget.gadgetbridge.util.GB
import nodomain.freeyourgadget.gadgetbridge.util.Prefs
import nodomain.freeyourgadget.gadgetbridge.util.StringUtils
import nodomain.freeyourgadget.gadgetbridge.util.XDatePreference
import nodomain.freeyourgadget.gadgetbridge.util.XTimePreference
import nodomain.freeyourgadget.gadgetbridge.util.kotlin.getDevice
import nodomain.freeyourgadget.gadgetbridge.util.preferences.MinMaxFloatWatcher
import nodomain.freeyourgadget.gadgetbridge.util.preferences.MinMaxTextWatcher
import nodomain.freeyourgadget.gadgetbridge.util.preferences.ScopedPrefsProvider
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import androidx.core.content.edit

@AndroidEntryPoint
class GarminRealtimeSettingsFragment : AbstractPreferenceFragment() {
    @Inject
    lateinit var deviceService: DeviceService

    @Inject
    lateinit var scopedPrefsProvider: ScopedPrefsProvider

    private var device: GBDevice? = null
    private var compositionId = ROOT_COMPOSITION_ID

    private var composition: GdiRealtimeSettings.Composition? = null
    private var settings: GdiRealtimeSettings.Settings? = null

    private val subSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        composition = null
        settings = null
    }

    private val mReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent) {
            val action = intent.action
            if (action == null) {
                LOG.error("Got null action")
                return
            }

            when (action) {
                ACTION_COMPOSITION_DEFINITION -> {
                    val incomingComposition = try {
                        GdiRealtimeSettings.Composition.parseFrom(intent.getByteArrayExtra(EXTRA_PROTOBUF))
                    } catch (e: com.google.protobuf.InvalidProtocolBufferException) {
                        // should never happen
                        LOG.error("Failed to parse protobuf for screen definition on compositionId={}", compositionId, e)
                        return
                    }
                    if (incomingComposition.compositionId != compositionId) {
                        return
                    }
                    LOG.debug("Got screen definition for compositionId={}", compositionId)
                    composition = incomingComposition
                }

                ACTION_SETTINGS_RESPONSE -> {
                    val incomingSettings = try {
                        GdiRealtimeSettings.Settings.parseFrom(intent.getByteArrayExtra(EXTRA_PROTOBUF))
                    } catch (e: com.google.protobuf.InvalidProtocolBufferException) {
                        // should never happen
                        LOG.error("Failed to parse protobuf for screen state on compositionId={}", compositionId, e)
                        return
                    }
                    if (incomingSettings.compositionId != compositionId) {
                        return
                    }
                    LOG.debug("Got screen state for compositionId={}", compositionId)
                    settings = incomingSettings
                }

                ACTION_SETTINGS_CHANGE_RESPONSE -> {
                    val settingsChangeResponse = try {
                        GdiRealtimeSettings.SettingsChangeResponse.parseFrom(intent.getByteArrayExtra(EXTRA_PROTOBUF))
                    } catch (e: com.google.protobuf.InvalidProtocolBufferException) {
                        // should never happen
                        LOG.error("Failed to parse protobuf for change", e)
                        return
                    }
                    if (settingsChangeResponse.updatedSettings.compositionId != compositionId) {
                        return
                    }

                    if (settingsChangeResponse.isExitInstance) {
                        LOG.debug("Returning from {}", compositionId)
                        requireActivity().onBackPressedDispatcher.onBackPressed()
                        return
                    }

                    LOG.debug("Got screen change for compositionId={}", compositionId)
                    requestConfiguration()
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

    private fun setCompositionId(compositionId: Int) {
        val args = arguments ?: Bundle()
        args.putInt(EXTRA_COMPOSITION_ID, compositionId)
        arguments = args
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val args = arguments ?: return
        device = args.getDevice()
        val currentDevice = device ?: return
        compositionId = args.getInt(EXTRA_COMPOSITION_ID, ROOT_COMPOSITION_ID)
        if (compositionId == 0) {
            return
        }

        LOG.info("Opened realtime preferences screen for {}", compositionId)

        preferenceManager.setSharedPreferencesName("garmin_rt_${currentDevice.address}")
        setPreferencesFromResource(R.xml.garmin_realtime_settings, rootKey)

        if (savedInstanceState != null) {
            savedInstanceState.getByteArray(STATE_COMPOSITION)?.let { bytes ->
                try {
                    composition = GdiRealtimeSettings.Composition.parseFrom(bytes)
                } catch (e: Exception) {
                    LOG.error("Failed to restore composition state", e)
                }
            }
            savedInstanceState.getByteArray(STATE_SETTINGS)?.let { bytes ->
                try {
                    settings = GdiRealtimeSettings.Settings.parseFrom(bytes)
                } catch (e: Exception) {
                    LOG.error("Failed to restore settings state", e)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        composition?.let { outState.putByteArray(STATE_COMPOSITION, it.toByteArray()) }
        settings?.let { outState.putByteArray(STATE_SETTINGS, it.toByteArray()) }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(ACTION_COMPOSITION_DEFINITION)
            addAction(ACTION_SETTINGS_RESPONSE)
            addAction(ACTION_SETTINGS_CHANGE_RESPONSE)
        }
        LocalBroadcastManager.getInstance(requireContext()).registerReceiver(mReceiver, filter)
    }

    override fun onResume() {
        super.onResume()
        if (composition == null || settings == null) {
            requestConfiguration()
        }
        reload()
    }

    override fun onStop() {
        LocalBroadcastManager.getInstance(requireContext()).unregisterReceiver(mReceiver)
        super.onStop()
    }

    private fun requestConfiguration() {
        val currentDevice = device ?: return
        if (compositionId == 0) {
            return
        }
        deviceService.forDevice(currentDevice).onReadConfiguration("compositionId:$compositionId")
    }

    fun reload() {
        val currentDevice = device ?: return
        val debug = scopedPrefsProvider.getDevicePrefs(currentDevice).getBoolean(PREF_DEBUG, BuildConfig.DEBUG)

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

        val composition = this.composition
        val settings = this.settings
        if (composition == null || settings == null) {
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
            pref.title = "Screen ID: $compositionId"
            pref.isPersistent = false
            pref.key = "rt_pref_header_$compositionId"
            prefScreen.addPreference(pref)
        }

        if (composition.hasTitle()) {
            (activity as GarminRealtimeSettingsActivity).setActionBarTitle(composition.title.text)
        }

        val rowValueById = mutableMapOf<Int, GdiRealtimeSettings.RowValue>()
        for (rowValue in settings.rowsList) {
            rowValueById[rowValue.rowId] = rowValue
        }

        for (compositionRow in composition.rowsList) {
            val rowValue = rowValueById[compositionRow.rowId]
            if (!compositionRow.hasLinkOptions() && compositionRow.type == RowType.REORDER_ITEM) {
                addReorderPreferences(activity, prefScreen, compositionRow)
                continue
            }

            val pref = if (compositionRow.hasLinkOptions()) {
                createLinkPreference(activity, compositionRow, rowValue, debug)
            } else {
                createRowPreference(activity, compositionRow, rowValue, debug)
            }

            if (StringUtils.isNullOrEmpty(pref.title)
                && compositionRow.type != RowType.TEXT
                && compositionRow.type != RowType.SPACER
            ) {
                pref.title = if (!StringUtils.isEmpty(compositionRow.title.text)) {
                    compositionRow.title.text
                } else {
                    activity.getString(R.string.unknown)
                }

                if (pref is DialogPreference) {
                    pref.dialogTitle = pref.title
                }
            }

            val icon = getIcon(compositionRow)
            if (icon != 0) {
                pref.setIcon(icon)
            } else {
                pref.isIconSpaceReserved = false
            }

            if (rowValue != null && !StringUtils.isEmpty(rowValue.doubleLabelSettings.subtext.text)) {
                pref.summary = rowValue.doubleLabelSettings.subtext.text.replace("%", "%%")
            }

            if (rowValue != null && rowValue.hasViewState()) {
                when (rowValue.viewState) {
                    ViewState.HIDDEN -> pref.isVisible = false
                    ViewState.DISABLED -> pref.isEnabled = false
                    else -> LOG.warn("Unknown state value {}", rowValue.viewState)
                }
            }

            if (!isSupported(compositionRow)) {
                if (debug){
                    LOG.info("Unsupported CompositionRow: {}", compositionRow)
                }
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
                sb.append("id=").append(compositionRow.rowId)
                sb.append(", type=").append(compositionRow.type)

                if (icon == 0 && compositionRow.hasIcon()) {
                    sb.append(", icon=").append(compositionRow.icon)
                }

                if (compositionRow.hasLinkOptions()) {
                    sb.append(", targetType=").append(compositionRow.linkOptions.linkType)
                    if (compositionRow.linkOptions.hasDestPage()) {
                        sb.append(", targetActivity=").append(compositionRow.linkOptions.destPage)
                    }
                }

                pref.summaryProvider = Preference.SummaryProvider<Preference> { sb.toString() }
            }

            pref.isPersistent = false
            pref.key = "rt_pref_${compositionId}_${compositionRow.rowId}"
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
        val composition = this.composition ?: return
        val currentDevice = device ?: return
        val debug = scopedPrefsProvider.getDevicePrefs(currentDevice).getBoolean(PREF_DEBUG, BuildConfig.DEBUG)

        for (menuItemDefinition in composition.menuItemsList) {
            val menuItem = menu.add(Menu.NONE, Menu.NONE, Menu.NONE, menuItemDefinition.title.text)
            menuItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)

            var supported = true
            if (menuItemDefinition.hasLinkOptions()) {
                when (menuItemDefinition.linkOptions.linkType) {
                    LinkType.INTERNAL,
                    LinkType.INTERNAL_REINSTANTIATE -> menuItem.setOnMenuItemClickListener(
                        InternalSubSettingsNavigator(menuItemDefinition.linkOptions.destCompositionId),
                    )

                    else -> {
                        if (debug) {
                            LOG.warn("MenuItem has unsupported LinkType={}: {}", menuItemDefinition.linkOptions.linkType, menuItemDefinition)
                        } else {
                            LOG.info("MenuItem has unsupported LinkType={}", menuItemDefinition.linkOptions.linkType)
                        }
                        supported = false
                    }
                }
            } else {
                if (debug) {
                    LOG.warn("MenuItem has no LinkType: {}", menuItemDefinition)
                } else {
                    LOG.info("MenuItem has no LinkType: {}", menuItemDefinition.title.text)
                }
                supported = false
            }

            if (!supported) {
                menuItem.isEnabled = false
                menuItem.isVisible = debug
            }
        }
    }

    private fun isSupported(compositionRow: GdiRealtimeSettings.CompositionRow): Boolean {
        if (!compositionRow.hasLinkOptions()) {
            return compositionRow.type in setOf(
                RowType.TEXT,
                RowType.HEADER,
                RowType.SPACER,
                RowType.TOGGLE,
                RowType.SINGLE_LABEL,
                RowType.DOUBLE_LABEL,
                RowType.SINGLE_LABEL_WITH_ACTION_ICON,
                RowType.ACTION,
                RowType.DEVICE_VIEW,
                RowType.FEATURE_SETUP,
                RowType.FIND_MY_DEVICE,
                RowType.PREFERRED_ACTIVITY_TRACKER,
                RowType.HELP_AND_INFO,
                RowType.AVAILABLE_ACCESSORIES,
                RowType.REORDER_ITEM,
                RowType.EDIT_TEXT,
                RowType.EMPTY_STATE_VIEW
            )
        }

        val linkOptions = compositionRow.linkOptions
        return when (linkOptions.linkType) {
            LinkType.INTERNAL,
            LinkType.INTERNAL_REINSTANTIATE,
            LinkType.SELECTION,
            LinkType.SELECTION_WITH_CONFIRMATION,
            LinkType.TOD_PICKER,
            LinkType.INTEGER_PICKER,
            LinkType.FLOAT_PICKER,
            LinkType.TIME_PICKER,
            LinkType.DEVICE_ONLY,
            LinkType.DATE_PICKER,
            LinkType.CIQ_LINK,
            LinkType.HEIGHT_PICKER -> true

            LinkType.EXTERNAL -> linkOptions.destPage in setOf(
                ExternalLinkDestination.GARMIN_PAY_SETUP,
                ExternalLinkDestination.TEXT_RESPONSE_SETUP,
                ExternalLinkDestination.MUSIC_PROVIDERS,
                ExternalLinkDestination.SOLAR_INTENSITY,
                ExternalLinkDestination.ECG_SETUP,
                ExternalLinkDestination.ECG_FEATURE,
            )

            else -> false
        }
    }

    private fun createLinkPreference(
        activity: FragmentActivity,
        compositionRow: GdiRealtimeSettings.CompositionRow,
        rowValue: GdiRealtimeSettings.RowValue?,
        debug: Boolean,
    ): Preference {
        val linkOptions = compositionRow.linkOptions
        return when (linkOptions.linkType) {
            LinkType.DATE_PICKER -> DatePicker(compositionRow).createPreference(activity, requireNotNull(rowValue))
            LinkType.FLOAT_PICKER -> FloatingPointPicker(compositionRow).createPreference(activity, requireNotNull(rowValue))
            LinkType.HEIGHT_PICKER -> HeightPicker(compositionRow).createPreference(activity, requireNotNull(rowValue))
            LinkType.INTEGER_PICKER -> IntegerPicker(compositionRow).createPreference(activity, requireNotNull(rowValue))
            LinkType.SELECTION -> SelectionPicker(compositionRow).createPreference(activity, requireNotNull(rowValue))
            LinkType.SELECTION_WITH_CONFIRMATION  -> SelectionPicker(compositionRow).createPreference(activity, requireNotNull(rowValue))
            LinkType.TIME_PICKER -> DurationPicker(compositionRow).createPreference(activity, requireNotNull(rowValue))
            LinkType.TOD_PICKER -> TimeOfDayPicker(compositionRow).createPreference(activity, requireNotNull(rowValue))

            LinkType.INTERNAL,
            LinkType.INTERNAL_REINSTANTIATE -> InternalSubSettingsNavigator(compositionRow).createPreference(activity)

            LinkType.EXTERNAL -> {
                val supported = linkOptions.destPage in setOf(
                    ExternalLinkDestination.GARMIN_PAY_SETUP,
                    ExternalLinkDestination.TEXT_RESPONSE_SETUP,
                    ExternalLinkDestination.MUSIC_PROVIDERS,
                    ExternalLinkDestination.SOLAR_INTENSITY,
                    ExternalLinkDestination.ECG_SETUP,
                    ExternalLinkDestination.ECG_FEATURE,
                )
                if (supported) {
                    Preference(activity).apply {
                        isVisible = scopedPrefsProvider.getDevicePrefs(requireNotNull(device))
                            .getBoolean(PREF_DEBUG, BuildConfig.DEBUG)
                        isEnabled = false
                    }
                } else {
                    if (debug) {
                        LOG.warn("Unknown ExternalLinkDestination={}: {}", linkOptions.destPage, compositionRow)
                    } else {
                        LOG.info("Unknown ExternalLinkDestination={}", linkOptions.destPage)
                    }
                    Preference(activity)
                }
            }

            LinkType.DEVICE_ONLY -> Preference(activity).apply {
                isVisible = scopedPrefsProvider.getDevicePrefs(requireNotNull(device))
                    .getBoolean(PREF_DEBUG, BuildConfig.DEBUG)
                isEnabled = false
            }

            LinkType.CIQ_LINK -> Preference(activity).apply {
                isVisible = scopedPrefsProvider.getDevicePrefs(requireNotNull(device))
                    .getBoolean(PREF_DEBUG, BuildConfig.DEBUG)
                isEnabled = false
            }

            else -> {
                if (debug) {
                    LOG.warn("Unknown LinkType={}: {}", linkOptions.linkType, compositionRow)
                } else {
                    LOG.info("Unknown LinkType={}", linkOptions.linkType)
                }
                Preference(activity)
            }
        }
    }

    private fun createRowPreference(
        activity: FragmentActivity,
        compositionRow: GdiRealtimeSettings.CompositionRow,
        rowValue: GdiRealtimeSettings.RowValue?,
        debug: Boolean,
    ): Preference {
        return when (compositionRow.type) {
            RowType.TEXT -> Preference(activity).apply { summary = compositionRow.title.text }
            RowType.HEADER -> PreferenceCategory(activity)
            RowType.SPACER -> PreferenceCategory(activity).apply { title = "" }
            RowType.TOGGLE -> TogglePreferenceRow(compositionRow).createPreference(activity, requireNotNull(rowValue))

            RowType.SINGLE_LABEL,
            RowType.DOUBLE_LABEL -> Preference(activity)
            RowType.SINGLE_LABEL_WITH_ACTION_ICON,
            RowType.ACTION -> ActionPreferenceRow(compositionRow).createPreference(activity)

            RowType.EMPTY_STATE_VIEW -> Preference(activity).apply { summary = compositionRow.emptyStateViewOptions.description.text }

            RowType.DEVICE_VIEW,
            RowType.FEATURE_SETUP,
            RowType.FIND_MY_DEVICE,
            RowType.PREFERRED_ACTIVITY_TRACKER,
            RowType.HELP_AND_INFO,
            RowType.AVAILABLE_ACCESSORIES -> Preference(activity).apply {
                isVisible = debug
                isEnabled = false
                if (debug) {
                    LOG.warn("Unsupported RowType={}: {}", compositionRow.type, compositionRow)
                }
            }

            RowType.EDIT_TEXT -> EditTextPreferenceRow(compositionRow).createPreference(activity, requireNotNull(rowValue))

            else -> {
                if (debug) {
                    LOG.warn("Unknown RowType={}: {}", compositionRow.type, compositionRow)
                } else {
                    LOG.info("Unknown RowType={}", compositionRow.type)
                }
                Preference(activity)
            }
        }
    }

    private fun addReorderPreferences(
        activity: FragmentActivity,
        prefScreen: PreferenceScreen,
        compositionRow: GdiRealtimeSettings.CompositionRow,
    ) {
        val listItems = compositionRow.reorderListOptions.listItemsList
        for ((i, reorderListItem) in listItems.withIndex()) {
            val sortPref = Preference(activity)
            val sortableOptions = ArrayList<RunnableListIconItem>(3)
            if (i > 0) {
                sortableOptions.add(
                    RunnableListIconItem(activity.getString(R.string.widget_move_up), R.drawable.ic_arrow_upward) {
                        sortPref.sendSettingsChange(reorderListItem.rowId) {
                            setReorderableItemChange(
                                GdiRealtimeSettings.ReorderableItemChange.newBuilder()
                                    .setNewListPosition(i - 1),
                            )
                        }
                    },
                )
            }
            if (i < listItems.size - 1) {
                sortableOptions.add(
                    RunnableListIconItem(activity.getString(R.string.widget_move_down), R.drawable.ic_arrow_downward) {
                        sortPref.sendSettingsChange(reorderListItem.rowId) {
                            setReorderableItemChange(
                                GdiRealtimeSettings.ReorderableItemChange.newBuilder()
                                    .setNewListPosition(i + 1),
                            )
                        }
                    },
                )
            }
            sortableOptions.add(
                RunnableListIconItem(activity.getString(R.string.appmananger_app_delete), R.drawable.ic_delete) {
                    sortPref.sendSettingsChange(reorderListItem.rowId) {
                        setReorderableItemChange(
                            GdiRealtimeSettings.ReorderableItemChange.newBuilder().setIsDelete(true),
                        )
                    }
                },
            )

            val sortOptionsAdapter = SimpleIconListAdapter(activity, sortableOptions)
            sortPref.title = reorderListItem.title.text
            sortPref.isPersistent = false
            sortPref.isIconSpaceReserved = false
            sortPref.key = "rt_pref_${compositionId}_${compositionRow.rowId}__${reorderListItem.rowId}"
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

    private inner class SelectionPicker(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) {
        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): Preference =
            ListPreference(activity).apply {
                var header: String? = null
                val labels = ArrayList<CharSequence>()
                val keys = ArrayList<CharSequence>()
                for ((optionIndex, selectionItem) in compositionRow.linkOptions.selectionOptions.rowsList.withIndex()) {
                    if (selectionItem.hasType() && selectionItem.type == RowType.HEADER) {
                        header = selectionItem.title.text
                    } else if (selectionItem.hasType() && selectionItem.type == RowType.SPACER) {
                        // skip
                    } else {
                        var label = selectionItem.title.text
                        if (header != null) {
                            label = "$header / $label"
                        }
                        labels.add(label)
                        keys.add(optionIndex.toString())
                    }
                }
                entries = labels.toTypedArray()
                entryValues = keys.toTypedArray()

                var selectedIndexKey: String? = null

                if (rowValue.hasDoubleLabelSettings()) {
                    val doubleLabelSettings = rowValue.doubleLabelSettings
                    if (doubleLabelSettings.hasSelectionSettings()) {
                        val selectionSettings = doubleLabelSettings.selectionSettings
                        if (selectionSettings.hasSelectedIndex()) {
                            selectedIndexKey = selectionSettings.selectedIndex.toString()
                        }
                    }
                }

                if (selectedIndexKey == null) {
                    if (rowValue.hasSingleLabelSelectionSettings()) {
                        val selectionSettings = rowValue.singleLabelSelectionSettings
                        if (selectionSettings.hasSelectedIndex()) {
                            selectedIndexKey = selectionSettings.selectedIndex.toString()
                        }
                    }
                }

                if (selectedIndexKey != null) {
                    if (keys.contains(selectedIndexKey)) {
                        value = selectedIndexKey
                    }
                }

                setOnPreferenceChangeListener { preference, newSelectedIndex ->
                    if (newSelectedIndex == null) {
                        LOG.error("Failed to find selection index for <null>")
                        return@setOnPreferenceChangeListener false
                    }

                    val newSelectedIndexInt = try {
                        newSelectedIndex.toString().toInt()
                    } catch (e: NumberFormatException) {
                        LOG.error("Failed to find selection index for {}", newSelectedIndex, e)
                        return@setOnPreferenceChangeListener false
                    }

                    preference.sendSettingsChange(compositionRow.rowId) {
                        setSelectionChange(
                            GdiRealtimeSettings.SelectionChange.newBuilder()
                                .setNewSelectedIndex(newSelectedIndexInt),
                        )
                    }
                    true
                }
            }
    }

    private inner class DatePicker(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) {
        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): Preference {
            val preference = XDatePreference(activity, null)
            val datePickerSettings = rowValue.doubleLabelSettings.datePickerSettings
            preference.setValue(
                datePickerSettings.selectedDate.year,
                datePickerSettings.selectedDate.month,
                datePickerSettings.selectedDate.day,
            )
            if (datePickerSettings.hasMinimumDate()) {
                val minDate = datePickerSettings.minimumDate
                val millis = try {
                    LocalDate.of(minDate.year, minDate.month, minDate.day)
                        .atStartOfDay(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                } catch (e: Exception) {
                    LOG.error("Failed to parse minimum date {}", minDate, e)
                    null
                }
                if (millis != null) {
                    preference.minDate = millis
                }
            }
            if (datePickerSettings.hasMaximumDate()) {
                val maxDate = datePickerSettings.maximumDate
                val millis = try {
                    LocalDate.of(maxDate.year, maxDate.month, maxDate.day)
                        .atStartOfDay(ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli()
                } catch (e: Exception) {
                    LOG.error("Failed to parse maximum date {}", maxDate, e)
                    null
                }
                if (millis != null) {
                    preference.maxDate = millis
                }
            }
            preference.summary = datePickerSettings.formattedValue.text
            preference.setOnPreferenceChangeListener { changedPreference, newDate ->
                val localDate = try {
                    LocalDate.parse(newDate.toString())
                } catch (e: Exception) {
                    LOG.error("Failed to parse date {}", newDate, e)
                    return@setOnPreferenceChangeListener false
                }

                changedPreference.sendSettingsChange(compositionRow.rowId) {
                    setDatePickerChange(
                        GdiRealtimeSettings.DatePickerChange.newBuilder()
                            .setNewDate(
                                GdiRealtimeSettings.Date.newBuilder()
                                    .setYear(localDate.year)
                                    .setMonth(localDate.monthValue)
                                    .setDay(localDate.dayOfMonth),
                            ),
                    )
                }
                true
            }
            return preference
        }
    }

    private inner class TimeOfDayPicker(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) {
        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): Preference {
            val preference = XTimePreference(activity, null)
            val todPickerSettings = rowValue.doubleLabelSettings.todPickerSettings
            preference.setValue(todPickerSettings.seconds / 3600, (todPickerSettings.seconds % 3600) / 60)
            if (todPickerSettings.hasTimeFormat()) {
                when (todPickerSettings.timeFormat) {
                    GdiRealtimeSettings.TODPickerSettings.TimeFormat.TWELVE_HOUR ->
                        preference.setFormat(XTimePreference.Format.FORMAT_12H)

                    GdiRealtimeSettings.TODPickerSettings.TimeFormat.TWENTY_FOUR_HOUR ->
                        preference.setFormat(XTimePreference.Format.FORMAT_24H)
                }
            }
            preference.summary = todPickerSettings.formattedValue.text
            preference.setOnPreferenceChangeListener { changedPreference, newSeconds ->
                val pieces = newSeconds.toString().split(":")
                if (pieces.size < 2) return@setOnPreferenceChangeListener false
                val hour = pieces[0].toIntOrNull() ?: return@setOnPreferenceChangeListener false
                val minute = pieces[1].toIntOrNull() ?: return@setOnPreferenceChangeListener false

                changedPreference.sendSettingsChange(compositionRow.rowId) {
                    setTodPickerChange(
                        GdiRealtimeSettings.TODPickerChange.newBuilder()
                            .setNewSeconds(hour * 3600 + minute * 60),
                    )
                }
                true
            }
            return preference
        }
    }

    private inner class HeightPicker(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) {
        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): Preference {
            val preference = EditTextPreference(activity)
            val heightPickerSettings = rowValue.doubleLabelSettings.heightPickerSettings
            preference.text = heightPickerSettings.heightValue.toString()
            preference.summary = heightPickerSettings.formattedValue.text
            if (heightPickerSettings.measurementUnit == GdiDataTypes.MeasurementUnit.METRIC) {
                preference.setDialogTitle(R.string.activity_prefs_height_cm)
                preference.setTitle(R.string.activity_prefs_height_cm)
            } else {
                preference.setDialogTitle(R.string.activity_prefs_height_inches)
                preference.setTitle(R.string.activity_prefs_height_inches)
            }
            preference.setOnBindEditTextListener { editText ->
                editText.inputType = InputType.TYPE_CLASS_NUMBER
                editText.addTextChangedListener(MinMaxTextWatcher(editText, 0, 300))
                editText.setSelection(editText.text.length)
            }
            preference.setOnPreferenceChangeListener { changedPreference, heightValue ->
                val heightValueInt = heightValue.toString().toIntOrNull() ?: return@setOnPreferenceChangeListener false
                changedPreference.sendSettingsChange(compositionRow.rowId) {
                    setHeightPickerValueChange(
                        GdiRealtimeSettings.HeightPickerValueChange.newBuilder()
                            .setHeightValue(heightValueInt)
                            .setMeasurementUnit(heightPickerSettings.measurementUnit),
                    )
                }
                true
            }
            return preference
        }
    }

    private inner class ActionPreferenceRow(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) : Preference.OnPreferenceClickListener {
        override fun onPreferenceClick(preference: Preference): Boolean {
            preference.sendSettingsChange(compositionRow.rowId)
            return true
        }

        fun createPreference(activity: FragmentActivity): Preference {
            val preference = Preference(activity)
            preference.onPreferenceClickListener = this
            return preference
        }
    }

    private inner class InternalSubSettingsNavigator(
        private val destCompositionId: Int,
    ) : Preference.OnPreferenceClickListener, MenuItem.OnMenuItemClickListener {
        constructor(compositionRow: GdiRealtimeSettings.CompositionRow) : this(
            compositionRow.linkOptions.destCompositionId,
        )

        private fun launch() {
            val newIntent = Intent(requireContext(), GarminRealtimeSettingsActivity::class.java).apply {
                putExtra(GBDevice.EXTRA_DEVICE, requireNotNull(device))
                putExtra(
                    GarminRealtimeSettingsActivity.EXTRA_COMPOSITION_ID,
                    destCompositionId,
                )
            }
            subSettingsLauncher.launch(newIntent)
        }

        override fun onPreferenceClick(preference: Preference): Boolean {
            launch()
            return true
        }

        override fun onMenuItemClick(item: MenuItem): Boolean {
            launch()
            return true
        }

        fun createPreference(activity: FragmentActivity): Preference {
            val preference = Preference(activity)
            preference.onPreferenceClickListener = this
            return preference
        }
    }

    private inner class TogglePreferenceRow(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) : Preference.OnPreferenceChangeListener {
        override fun onPreferenceChange(preference: Preference, newToggleValue: Any): Boolean {
            val newToggleValueBoolean = newToggleValue as? Boolean ?: return false
            preference.sendSettingsChange(compositionRow.rowId) {
                setToggleChange(
                    GdiRealtimeSettings.ToggleChange.newBuilder()
                        .setNewToggleValue(newToggleValueBoolean),
                )
            }
            return true
        }

        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): SwitchPreferenceCompat {
            val preference = SwitchPreferenceCompat(activity)
            preference.layoutResource = R.layout.preference_checkbox
            val toggleSettings = rowValue.toggleSettings
            preference.isChecked = toggleSettings.toggleValue
            preference.summary = toggleSettings.subtext.text
            preference.onPreferenceChangeListener = this
            return preference
        }
    }

    private inner class EditTextPreferenceRow(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) : EditTextPreference.OnBindEditTextListener, Preference.OnPreferenceChangeListener {
        override fun onBindEditText(editText: EditText) {
            val editTextOptions = compositionRow.editTextOptions
            editText.inputType = when (editTextOptions.editTextType) {
                GdiRealtimeSettings.EditTextOptions.KeyBoardType.INTEGER ->
                    InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED

                GdiRealtimeSettings.EditTextOptions.KeyBoardType.DECIMAL ->
                    InputType.TYPE_CLASS_NUMBER or
                        InputType.TYPE_NUMBER_FLAG_DECIMAL or
                        InputType.TYPE_NUMBER_FLAG_SIGNED

                else -> InputType.TYPE_CLASS_TEXT
            }
            if (editTextOptions.hasEditTextProperties()
                && editTextOptions.editTextProperties.hasMaximumCodePointLength()
            ) {
                editText.setFilters(
                    arrayOf(InputFilter.LengthFilter(editTextOptions.editTextProperties.maximumCodePointLength)),
                )
            }
            editText.setSelection(editText.text.length)
        }

        override fun onPreferenceChange(preference: Preference, newEditTextValue: Any): Boolean {
            preference.sendSettingsChange(compositionRow.rowId) {
                setEditTextValueChange(
                    GdiRealtimeSettings.EditTextValueChange.newBuilder()
                        .setNewEditTextValue(newEditTextValue.toString()),
                )
            }
            return true
        }

        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): EditTextPreference {
            return EditTextPreference(activity).apply {
                text = rowValue.editTextSettings.editTextValue.text
                setOnBindEditTextListener(this@EditTextPreferenceRow)
                setOnPreferenceChangeListener(this@EditTextPreferenceRow)
            }
        }
    }

    private inner class IntegerPicker(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) : EditTextPreference.OnBindEditTextListener, Preference.OnPreferenceChangeListener {
        override fun onBindEditText(editText: EditText) {
            editText.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            var minimum = Int.MIN_VALUE
            var maximum = Int.MAX_VALUE
            if (compositionRow.linkOptions.integerPickerOptions.hasMinimum()) {
                minimum = compositionRow.linkOptions.integerPickerOptions.minimum
            }
            if (compositionRow.linkOptions.integerPickerOptions.hasMaximum()) {
                maximum = compositionRow.linkOptions.integerPickerOptions.maximum
            }
            editText.addTextChangedListener(MinMaxTextWatcher(editText, minimum, maximum))
            editText.setSelection(editText.text.length)
        }

        override fun onPreferenceChange(preference: Preference, newIntegerValue: Any): Boolean {
            val newIntegerValueInt = newIntegerValue.toString().toIntOrNull() ?: return false
            preference.sendSettingsChange(compositionRow.rowId) {
                setIntegerPickerChange(
                    GdiRealtimeSettings.IntegerPickerChange.newBuilder()
                        .setNewIntegerValue(newIntegerValueInt),
                )
            }
            return true
        }

        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): Preference {
            val preference = EditTextPreference(activity)
            val integerPickerSettings = rowValue.doubleLabelSettings.integerPickerSettings
            preference.text = integerPickerSettings.integerValue.toString()
            preference.summary = integerPickerSettings.formattedValue.text
            preference.setOnBindEditTextListener(this)
            preference.setOnPreferenceChangeListener(this)
            return preference
        }
    }

    private inner class DurationPicker(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) : EditTextPreference.OnBindEditTextListener, Preference.OnPreferenceChangeListener {
        override fun onBindEditText(editText: EditText) {
            editText.inputType = InputType.TYPE_CLASS_NUMBER
            var minTimeSeconds = 0
            var maxTimeSeconds = Int.MAX_VALUE
            if (compositionRow.linkOptions.timePickerOptions.hasMinTimeSeconds()) {
                minTimeSeconds = compositionRow.linkOptions.timePickerOptions.minTimeSeconds
            }
            if (compositionRow.linkOptions.timePickerOptions.hasMaxTimeSeconds()) {
                maxTimeSeconds = compositionRow.linkOptions.timePickerOptions.maxTimeSeconds
            }
            editText.addTextChangedListener(MinMaxTextWatcher(editText, minTimeSeconds, maxTimeSeconds))
            editText.setSelection(editText.text.length)
        }

        override fun onPreferenceChange(preference: Preference, newSeconds: Any): Boolean {
            val newSecondsInt = newSeconds.toString().toIntOrNull() ?: return false
            preference.sendSettingsChange(compositionRow.rowId) {
                setTimePickerChange(
                    GdiRealtimeSettings.TimePickerChange.newBuilder()
                        .setNewSeconds(newSecondsInt),
                )
            }
            return true
        }

        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): Preference {
            val preference = EditTextPreference(activity)
            val timePickerSettings = rowValue.doubleLabelSettings.timePickerSettings
            preference.text = timePickerSettings.seconds.toString()
            preference.summary = timePickerSettings.formattedValue.text
            preference.setOnBindEditTextListener(this)
            preference.setOnPreferenceChangeListener(this)
            return preference
        }
    }

    private inner class FloatingPointPicker(
        private val compositionRow: GdiRealtimeSettings.CompositionRow,
    ) : EditTextPreference.OnBindEditTextListener, Preference.OnPreferenceChangeListener {
        override fun onBindEditText(editText: EditText) {
            editText.inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL or
                InputType.TYPE_NUMBER_FLAG_SIGNED
            var minimum = -Float.MAX_VALUE
            var maximum = Float.MAX_VALUE
            if (compositionRow.linkOptions.floatPickerOptions.hasMinimum()) {
                minimum = compositionRow.linkOptions.floatPickerOptions.minimum
            }
            if (compositionRow.linkOptions.floatPickerOptions.hasMaximum()) {
                maximum = compositionRow.linkOptions.floatPickerOptions.maximum
            }
            editText.addTextChangedListener(MinMaxFloatWatcher(editText, minimum, maximum))
            editText.setSelection(editText.text.length)
        }

        override fun onPreferenceChange(preference: Preference, newFloatValue: Any): Boolean {
            val newFloatValueParsed = newFloatValue.toString().toFloatOrNull() ?: return false
            preference.sendSettingsChange(compositionRow.rowId) {
                setFloatPickerChange(
                    GdiRealtimeSettings.FloatPickerChange.newBuilder()
                        .setNewFloatValue(newFloatValueParsed),
                )
            }
            return true
        }

        fun createPreference(activity: FragmentActivity, rowValue: GdiRealtimeSettings.RowValue): EditTextPreference {
            val preference = EditTextPreference(activity)
            val floatPickerSettings = rowValue.doubleLabelSettings.floatPickerSettings
            preference.text = floatPickerSettings.floatValue.toString()
            preference.summary = floatPickerSettings.formattedValue.text
            preference.setOnBindEditTextListener(this)
            preference.onPreferenceChangeListener = this
            return preference
        }
    }

    @DrawableRes
    private fun getIcon(compositionRow: GdiRealtimeSettings.CompositionRow): Int {
        if (!compositionRow.hasIcon()) {
            return 0
        }

        return when (compositionRow.icon) {
            Icon.GARMIN_PAY -> R.drawable.ic_credit_card
            Icon.TEXT_RESPONSES -> R.drawable.ic_reply
            Icon.WATCH_FACE -> R.drawable.ic_access_time
            Icon.WIDGETS -> R.drawable.ic_widgets
            Icon.CONTROLS -> R.drawable.ic_menu
            Icon.ACTIVITIES_AND_APPS -> R.drawable.ic_activity_unknown_small
            Icon.SHORTCUT -> R.drawable.ic_shortcut
            Icon.NOTIFICATIONS_AND_ALERTS -> R.drawable.ic_notifications
            Icon.WRIST_HR -> R.drawable.ic_heartrate
            Icon.ALARMS -> R.drawable.ic_access_alarms
            Icon.SENSORS_AND_ACCESSORIES,
            Icon.WATCH_SENSORS -> R.drawable.ic_sensor_calibration
            Icon.ACCESSORIES,
            Icon.CONNECTIVITY -> R.drawable.ic_bluetooth_searching
            Icon.MAP -> R.drawable.ic_map
            Icon.MUSIC -> R.drawable.ic_music_note
            Icon.PHONE -> R.drawable.ic_phone
            Icon.AUDIO_PROMPTS,
            Icon.SOUND_AND_VIB -> R.drawable.ic_volume_up
            Icon.DISPLAY_AND_BRIGHTNESS -> R.drawable.ic_wb_sunny
            Icon.FOCUS_MODES -> R.drawable.ic_focus
            Icon.USER_PROFILE -> R.drawable.ic_person
            Icon.SAFETY -> R.drawable.ic_emergency
            Icon.ACTIVITY_TRACKING -> R.drawable.ic_activity_unknown_small
            Icon.NAVIGATION -> R.drawable.ic_navigation
            Icon.POWER_SETTINGS -> R.drawable.ic_battery
            Icon.SYSTEM_SETTINGS -> R.drawable.ic_settings
            Icon.SOLAR_OPTIONS -> R.drawable.ic_wb_sunny
            Icon.APPEARANCE -> R.drawable.ic_paint
            Icon.HEALTH_AND_WELLNESS -> R.drawable.ic_health
            Icon.ACCESSIBILITY -> R.drawable.ic_accessibility_new
            Icon.ADD_ACTION -> R.drawable.ic_add_gray
            Icon.DELETE_ACTION -> R.drawable.ic_remove
            Icon.INREACH_TRACKING -> R.drawable.ic_share_location
            Icon.INREACH_REMOTE -> R.drawable.ic_settings_remote
            Icon.SOUND_SETTINGS -> R.drawable.ic_notifications_active
            Icon.DISPLAY -> R.drawable.ic_device_display
            else -> {
                LOG.info("no icon mapping found for: {}", compositionRow.icon)
                0
            }
        }
    }

    private fun Preference.sendSettingsChange(
        rowId: Int,
        configure: GdiRealtimeSettings.SettingsChangeRequest.Builder.() -> Unit = {},
    ) {
        isEnabled = false
        val settingsChangeRequest = GdiRealtimeSettings.SettingsChangeRequest.newBuilder()
            .setCompositionId(compositionId)
            .setRowId(rowId)
            .apply(configure)
        sendSettingsChangeRequest(settingsChangeRequest)
    }

    private fun sendSettingsChangeRequest(settingsChangeRequest: GdiRealtimeSettings.SettingsChangeRequest.Builder) {
        composition = null
        settings = null
        val smart = Smart.newBuilder()
            .setRealtimeSettingsService(
                GdiRealtimeSettings.RealtimeSettingsService.newBuilder()
                    .setSettingsChangeRequest(settingsChangeRequest),
            )
            .build()
        val currentDevice = device ?: return
        deviceService.forDevice(currentDevice).onSendConfiguration("protobuf:${GB.hexdump(smart.toByteArray())}")
    }

    fun toggleDebug() {
        val currentDevice = device ?: return
        val prefs: Prefs = scopedPrefsProvider.getDevicePrefs(currentDevice)
        prefs.preferences.edit {
            putBoolean(PREF_DEBUG, !prefs.getBoolean(PREF_DEBUG, BuildConfig.DEBUG))
        }

        reload()
    }

    fun shareDebug() {
        val sb = StringBuilder()
        sb.append("compositionId: ").append(compositionId)
        sb.append("\n")

        sb.append("composition: ")
        sb.append(composition?.let { GB.hexdump(it.toByteArray()) } ?: "null")
        sb.append("\n")

        sb.append("settings: ")
        sb.append(settings?.let { GB.hexdump(it.toByteArray()) } ?: "null")
        sb.append("\n")

        try {
            ShareCompat.IntentBuilder(requireActivity())
                .setType("text/plain")
                .setSubject("Garmin Settings Screen $compositionId")
                .setText(sb.toString())
                .setChooserTitle("Share debug info")
                .startChooser()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "Failed to share text", Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        private val LOG: Logger = LoggerFactory.getLogger(GarminRealtimeSettingsFragment::class.java)

        const val EXTRA_COMPOSITION_ID = "compositionId"
        const val PREF_DEBUG = "garmin_rt_debug_mode"
        const val ROOT_COMPOSITION_ID: Int = GdiRealtimeSettings.WellKnownCompositionId.DEVICE_SETTINGS_HOME_VALUE

        const val EXTRA_PROTOBUF = "protobuf"
        const val ACTION_COMPOSITION_DEFINITION = "nodomain.freeyourgadget.gadgetbridge.garmin.realtime_settings.composition_definition"
        const val ACTION_SETTINGS_RESPONSE = "nodomain.freeyourgadget.gadgetbridge.garmin.realtime_settings.settings_response"
        const val ACTION_SETTINGS_CHANGE_RESPONSE = "nodomain.freeyourgadget.gadgetbridge.garmin.realtime_settings.settings_change_response"

        const val STATE_COMPOSITION = "state_composition"
        const val STATE_SETTINGS = "state_settings"

        @JvmStatic
        fun newInstance(device: GBDevice?, compositionId: Int): GarminRealtimeSettingsFragment {
            return GarminRealtimeSettingsFragment().apply {
                setDevice(device)
                setCompositionId(compositionId)
            }
        }
    }
}
