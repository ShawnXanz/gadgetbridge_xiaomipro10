/*  Copyright (C) 2026 Pedro Esteves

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
package nodomain.freeyourgadget.gadgetbridge.devices.veryfit;

import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.R;

/**
 * ID208 Plus smartwatch (IDO/VeryFit 0x0AF0 dialect, firmware v1.01.17).
 * Protocol reverse-engineered and verified on hardware; see
 * https://github.com/pedromaresteves/id208-reader/blob/main/docs/PROTOCOL.md
 */
public class ID208PlusCoordinator extends VeryFitCoordinator {

    @Override
    protected Pattern getSupportedDeviceName() {
        return Pattern.compile("^ID208 Plus$");
    }

    @Override
    public String getManufacturer() {
        return "IDO";
    }

    @Override
    public int getDeviceNameResource() {
        return R.string.devicetype_id208_plus;
    }
}
