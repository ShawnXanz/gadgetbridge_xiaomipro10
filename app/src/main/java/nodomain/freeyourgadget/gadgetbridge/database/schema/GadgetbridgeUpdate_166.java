/*  Copyright (C) 2026 Dany Mestas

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
package nodomain.freeyourgadget.gadgetbridge.database.schema;

import android.database.sqlite.SQLiteDatabase;

import nodomain.freeyourgadget.gadgetbridge.database.DBUpdateScript;
import nodomain.freeyourgadget.gadgetbridge.entities.WorkoutUploadDao;

/**
 * Schema 165 and earlier stored a hash of the exported file in the PAYLOAD_HASH of a workout
 * upload, which can never match the fingerprint of the track sources stored from 166 (see
 * WorkoutUploadStore.trackHashOf). It is cleared, so each upload takes the track as it is now on
 * its next sync rather than reading as a changed track.
 */
public class GadgetbridgeUpdate_166 implements DBUpdateScript {
    @Override
    public void upgradeSchema(final SQLiteDatabase db) {
        db.execSQL("UPDATE \"" + WorkoutUploadDao.TABLENAME + "\" SET \""
                + WorkoutUploadDao.Properties.PayloadHash.columnName + "\" = NULL");
    }

    @Override
    public void downgradeSchema(final SQLiteDatabase db) {
    }
}
