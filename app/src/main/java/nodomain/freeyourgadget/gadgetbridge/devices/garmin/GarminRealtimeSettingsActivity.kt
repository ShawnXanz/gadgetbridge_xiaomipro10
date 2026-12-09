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
import androidx.core.view.MenuProvider
import androidx.lifecycle.Lifecycle
import androidx.preference.PreferenceFragmentCompat
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractPreferenceFragment
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractSettingsActivityV2
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.util.GB
import nodomain.freeyourgadget.gadgetbridge.util.kotlin.getDevice

class GarminRealtimeSettingsActivity : AbstractSettingsActivityV2() {
    private var device: GBDevice? = null
    private var compositionId = 0

    override fun newFragment(): PreferenceFragmentCompat {
        return GarminRealtimeSettingsFragment.newInstance(device, compositionId)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        device = intent.getDevice()
        compositionId = intent.getIntExtra(EXTRA_COMPOSITION_ID, GarminRealtimeSettingsFragment.ROOT_COMPOSITION_ID)

        super.onCreate(savedInstanceState)

        if (device?.isInitialized != true) {
            GB.toast(getString(R.string.watch_not_connected), Toast.LENGTH_SHORT, GB.INFO)
            finish()
            return
        }

        addMenuProvider(
            object : MenuProvider {
                override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                    getFragment()?.populateMenu(menu)
                    menuInflater.inflate(R.menu.menu_garmin_realtime_settings, menu)
                }

                override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                    return when (menuItem.itemId) {
                        R.id.garmin_rt_debug_toggle -> {
                            getFragment()?.toggleDebug()
                            true
                        }

                        R.id.garmin_rt_debug_share -> {
                            getFragment()?.shareDebug()
                            true
                        }

                        android.R.id.home -> {
                            onBackPressedDispatcher.onBackPressed()
                            true
                        }

                        else -> false
                    }
                }
            },
            this,
            Lifecycle.State.STARTED,
        )
    }

    private fun getFragment(): GarminRealtimeSettingsFragment? {
        val fragment = supportFragmentManager.findFragmentByTag(AbstractPreferenceFragment.FRAGMENT_TAG)
        return fragment as? GarminRealtimeSettingsFragment
    }

    companion object {
        const val EXTRA_COMPOSITION_ID = "compositionId"
    }
}
