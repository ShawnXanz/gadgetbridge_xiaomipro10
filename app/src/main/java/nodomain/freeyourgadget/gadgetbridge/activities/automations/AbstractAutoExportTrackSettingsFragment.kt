/*  Copyright (C) 2026 Dany Mestas, José Rebelo, Thomas Kuehne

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
package nodomain.freeyourgadget.gadgetbridge.activities.automations

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.XmlRes
import androidx.core.content.edit
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import nodomain.freeyourgadget.gadgetbridge.GBApplication
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractPreferenceFragment
import nodomain.freeyourgadget.gadgetbridge.util.GB
import nodomain.freeyourgadget.gadgetbridge.util.UriUtils
import org.slf4j.LoggerFactory

abstract class AbstractAutoExportTrackSettingsFragment(
    @XmlRes private val preferencesResId: Int,
    private val prefKeyDirectory: String,
    private val prefKeySelectedDevices: String,
) : AbstractPreferenceFragment() {

    companion object {
        private val LOG = LoggerFactory.getLogger(AbstractAutoExportTrackSettingsFragment::class.java)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(preferencesResId, rootKey)

        setupCustomDirectoryPreference()
        setupDeviceSelection()
    }

    private fun setupCustomDirectoryPreference() {
        val gbPrefs = GBApplication.getPrefs()

        val customDirectoryPicker = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result: ActivityResult? ->
            if (result?.resultCode != Activity.RESULT_OK) {
                return@registerForActivityResult
            }
            val uri = result.data?.data
            LOG.info("Got {} for export directory (pref key: {})", uri, prefKeyDirectory)
            if (uri == null) {
                return@registerForActivityResult
            }

            val oldLocation = gbPrefs.getString(prefKeyDirectory, null)
            val updated = UriUtils.updatePersistableUriPermission(
                context = requireContext(),
                oldUriString = oldLocation,
                newUri = uri,
                intentFlags = result.data?.flags
            )

            if (updated) {
                gbPrefs.preferences.edit {
                    putString(prefKeyDirectory, uri.toString())
                }
            } else {
                GB.toast(
                    requireContext(),
                    getString(R.string.auto_export_invalid_location, uri.toString()),
                    Toast.LENGTH_LONG,
                    GB.ERROR
                )
            }

            val currentUri = gbPrefs.getString(prefKeyDirectory, "")
            updateCustomDirectorySummary(currentUri)
        }

        val customDirPref = findPreference<Preference>(prefKeyDirectory)
        customDirPref?.setOnPreferenceClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            intent.addFlags(
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            customDirectoryPicker.launch(intent)
            true
        }

        val currentUri = gbPrefs.getString(prefKeyDirectory, "")
        updateCustomDirectorySummary(currentUri)
    }

    private fun updateCustomDirectorySummary(uriString: String) {
        val customDirPref = findPreference<Preference>(prefKeyDirectory)
        if (uriString.isEmpty()) {
            customDirPref?.summary = getString(R.string.not_set)
        } else {
            customDirPref?.summary = UriUtils.resolveLocationSummary(
                requireContext(),
                uriString
            )
        }
    }

    private fun setupDeviceSelection() {
        val selectedDevicesPref =
            findPreference<MultiSelectListPreference>(prefKeySelectedDevices)

        // Populate device list
        val devices = GBApplication.app().deviceManager.devices
            .filter { it.deviceCoordinator.supportsRecordedActivities(it) }
        val deviceAddresses = devices.map { it.address }
        val deviceNames = devices.map { it.aliasOrName }

        selectedDevicesPref?.entryValues = deviceAddresses.toTypedArray()
        selectedDevicesPref?.entries = deviceNames.toTypedArray()
    }
}
