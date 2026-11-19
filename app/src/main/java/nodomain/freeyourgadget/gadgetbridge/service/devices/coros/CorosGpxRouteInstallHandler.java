/*  Copyright (C) 2026 Rafał Wiśniewski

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.coros;

import android.content.Context;
import android.net.Uri;

import nodomain.freeyourgadget.gadgetbridge.devices.GpxRouteInstallHandler;
import nodomain.freeyourgadget.gadgetbridge.devices.coros.CorosNomadCoordinator;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

/**
 * Installs a GPX track as a route on the watch. Only the NOMAD is enabled: its route library was
 * verified on hardware (100 slots, 13-byte entries), no other model of the family was.
 */
public class CorosGpxRouteInstallHandler extends GpxRouteInstallHandler {
    public CorosGpxRouteInstallHandler(final Uri uri, final Context context) {
        super(uri, context);
    }

    @Override
    protected boolean isCompatible(final GBDevice device) {
        return device.getDeviceCoordinator() instanceof CorosNomadCoordinator;
    }
}
