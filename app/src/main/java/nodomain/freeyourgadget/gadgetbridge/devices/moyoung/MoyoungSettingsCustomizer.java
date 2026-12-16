/*  Copyright (C) 2026 ITESaurabh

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
package nodomain.freeyourgadget.gadgetbridge.devices.moyoung;

import android.os.Parcel;

import androidx.annotation.NonNull;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;

import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsCustomizer;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsHandler;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

public class MoyoungSettingsCustomizer implements DeviceSpecificSettingsCustomizer {
    public static final Creator<MoyoungSettingsCustomizer> CREATOR = new Creator<MoyoungSettingsCustomizer>() {
        @Override
        public MoyoungSettingsCustomizer createFromParcel(final Parcel in) {
            return new MoyoungSettingsCustomizer();
        }

        @Override
        public MoyoungSettingsCustomizer[] newArray(final int size) {
            return new MoyoungSettingsCustomizer[size];
        }
    };

    @Override
    public void onPreferenceChange(final Preference preference, final DeviceSpecificSettingsHandler handler) {
    }

    @Override
    public void customizeSettings(final DeviceSpecificSettingsHandler handler, final Prefs prefs, final String rootKey) {
        final ListPreference watchFace = handler.findPreference(MoyoungConstants.PREF_MOYOUNG_WATCH_FACE);
        if (watchFace != null) {
            final AbstractMoyoungDeviceCoordinator coordinator = (AbstractMoyoungDeviceCoordinator) handler.getDevice().getDeviceCoordinator();
            final int count = Math.min(coordinator.getWatchFaceCount(), watchFace.getEntries().length);
            watchFace.setEntries(Arrays.copyOf(watchFace.getEntries(), count));
            watchFace.setEntryValues(Arrays.copyOf(watchFace.getEntryValues(), count));
        }
    }

    @Override
    public Set<String> getPreferenceKeysWithSummary() {
        return Collections.emptySet();
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(@NonNull final Parcel dest, final int flags) {
    }
}
