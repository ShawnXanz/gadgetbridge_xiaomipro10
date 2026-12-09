/*  Copyright (C) 2024-2026 José Rebelo, Thomas Kuehne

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

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.widget.Toast
import androidx.preference.PreferenceFragmentCompat
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractPreferenceFragment
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractSettingsActivityV2
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.util.GB
import nodomain.freeyourgadget.gadgetbridge.util.kotlin.getParcelableCompat

class GarminRealtimeSettingsActivity : AbstractSettingsActivityV2() {
    private var device: GBDevice? = null
    private var compositionId = 0

    override fun newFragment(): PreferenceFragmentCompat {
        return GarminRealtimeSettingsFragment.newInstance(device, compositionId)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        device = intent.getParcelableCompat(GBDevice.EXTRA_DEVICE)
        compositionId = intent.getIntExtra(EXTRA_COMPOSITION_ID, GarminRealtimeSettingsFragment.ROOT_COMPOSITION_ID)

        super.onCreate(savedInstanceState)

        if (device?.isInitialized != true) {
            GB.toast(getString(R.string.watch_not_connected), Toast.LENGTH_SHORT, GB.INFO)
            finish()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val inflater: MenuInflater = menuInflater
        getFragment()?.populateMenu(menu)
        inflater.inflate(R.menu.menu_garmin_realtime_settings, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.garmin_rt_debug_toggle -> {
                getFragment()?.toggleDebug()
                return true
            }

            R.id.garmin_rt_debug_share -> {
                getFragment()?.shareDebug()
                return true
            }
        }

        return super.onOptionsItemSelected(item)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        getFragment()?.refreshFromDevice()
    }

    private fun getFragment(): GarminRealtimeSettingsFragment? {
        val fragment = supportFragmentManager.findFragmentByTag(AbstractPreferenceFragment.FRAGMENT_TAG)
        return fragment as? GarminRealtimeSettingsFragment
    }

    companion object {
        const val EXTRA_COMPOSITION_ID = "compositionId"
    }
}
