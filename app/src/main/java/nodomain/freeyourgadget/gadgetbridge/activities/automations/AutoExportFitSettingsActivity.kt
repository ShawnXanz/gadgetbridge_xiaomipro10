/*  Copyright (C) 2026 Dany Mestas, Thomas Kuehne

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

import androidx.preference.PreferenceFragmentCompat
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractSettingsActivityV2
import nodomain.freeyourgadget.gadgetbridge.util.GBPrefs

class AutoExportFitSettingsActivity : AbstractSettingsActivityV2() {
    override fun newFragment(): PreferenceFragmentCompat {
        return AutoExportFitSettingsFragment()
    }

    companion object {
        class AutoExportFitSettingsFragment : AbstractAutoExportTrackSettingsFragment(
            preferencesResId = R.xml.auto_export_fit_settings,
            prefKeyDirectory = GBPrefs.AUTO_EXPORT_FIT_DIRECTORY,
            prefKeySelectedDevices = GBPrefs.AUTO_EXPORT_FIT_SELECTED_DEVICES,
        )
    }
}
