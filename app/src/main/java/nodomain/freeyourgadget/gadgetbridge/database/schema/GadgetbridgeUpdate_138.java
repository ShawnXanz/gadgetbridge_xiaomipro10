/*  Copyright (C) 2026 Gadgetbridge contributors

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

import de.greenrobot.dao.Property;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.database.DBUpdateScript;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepSnoreSampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepTimeSampleDao;

/**
 * Persist the structured fields that Xiaomi added to sleep report format v6. The complete raw
 * activity file remains the lossless source of truth; these nullable columns and the snore table
 * make the fields that are already understood queryable by Gadgetbridge.
 */
public class GadgetbridgeUpdate_138 implements DBUpdateScript {
    @Override
    public void upgradeSchema(final SQLiteDatabase db) {
        final String table = XiaomiSleepTimeSampleDao.TABLENAME;
        final Property[] newColumns = new Property[]{
                XiaomiSleepTimeSampleDao.Properties.SleepFull,
                XiaomiSleepTimeSampleDao.Properties.SleepRespiratoryQuality,
                XiaomiSleepTimeSampleDao.Properties.SleepEfficiency,
                XiaomiSleepTimeSampleDao.Properties.AsleepDuration,
                XiaomiSleepTimeSampleDao.Properties.InBedDuration,
                XiaomiSleepTimeSampleDao.Properties.GoBedTime,
                XiaomiSleepTimeSampleDao.Properties.LeaveBedTime,
                XiaomiSleepTimeSampleDao.Properties.HrvAverage,
                XiaomiSleepTimeSampleDao.Properties.HrvStandardDeviation,
                XiaomiSleepTimeSampleDao.Properties.HrvMedian,
                XiaomiSleepTimeSampleDao.Properties.HrvLowerPercentile,
                XiaomiSleepTimeSampleDao.Properties.HrvUpperPercentile,
                XiaomiSleepTimeSampleDao.Properties.HrvMiddlePercentile,
                XiaomiSleepTimeSampleDao.Properties.HrvTimestamp,
                XiaomiSleepTimeSampleDao.Properties.HrvMax,
                XiaomiSleepTimeSampleDao.Properties.HrvMin,
                XiaomiSleepTimeSampleDao.Properties.HrvBaselineMax,
                XiaomiSleepTimeSampleDao.Properties.HrvBaselineMin,
        };

        for (final Property property : newColumns) {
            if (!DBHelper.existsColumn(table, property.columnName, db)) {
                db.execSQL("ALTER TABLE " + table + " ADD COLUMN \""
                        + property.columnName + "\" INTEGER");
            }
        }

        XiaomiSleepSnoreSampleDao.createTable(db, true);
    }

    @Override
    public void downgradeSchema(final SQLiteDatabase db) {
    }
}
