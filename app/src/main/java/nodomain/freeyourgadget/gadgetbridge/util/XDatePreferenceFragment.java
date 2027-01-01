/*  Copyright (C) 2024 José Rebelo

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
package nodomain.freeyourgadget.gadgetbridge.util;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;
import androidx.preference.DialogPreference;

import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.CompositeDateValidator;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

public class XDatePreferenceFragment extends DialogFragment {
    private static final Logger LOG = LoggerFactory.getLogger(XDatePreferenceFragment.class);

    private static final String ARG_KEY = "key";
    private static final String PICKER_TAG = "date_picker";

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setShowsDialog(false);

        //noinspection unchecked
        MaterialDatePicker<Long> picker = (MaterialDatePicker<Long>) getChildFragmentManager()
            .findFragmentByTag(PICKER_TAG);

        if (picker == null) {
            final XDatePreference preference = findDatePreference();
            if (preference == null) {
                dismiss();
                return;
            }
            picker = createPicker(preference);
            picker.show(getChildFragmentManager(), PICKER_TAG);
        }

        // A restored picker does not have the listeners
        picker.addOnPositiveButtonClickListener(this::onDateSelected);
        picker.addOnDismissListener(dialog -> {
            // When the activity is recreated, the picker is also dismissed. Keep the fragment.
            if (!isStateSaved()) {
                dismiss();
            }
        });
    }

    @Nullable
    private XDatePreference findDatePreference() {
        final String key = requireArguments().getString(ARG_KEY);
        final XDatePreference preference = getTargetFragment() instanceof DialogPreference.TargetFragment target
            ? target.findPreference(key)
            : null;
        if (preference == null) {
            LOG.warn("Date preference {} not found", key);
        }
        return preference;
    }

    private void onDateSelected(final long selection) {
        final XDatePreference preference = findDatePreference();
        if (preference == null) {
            return;
        }

        final LocalDate date = DateTimeUtils.utcMillisToLocalDate(selection);
        preference.setValue(date.getYear(), date.getMonthValue(), date.getDayOfMonth());
        preference.callChangeListener(preference.getPrefValue());
    }

    @NonNull
    private static MaterialDatePicker<Long> createPicker(final XDatePreference preference) {
        long selection = LocalDate.of(preference.getYear(), preference.getMonth(), preference.getDay())
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli();

        final CalendarConstraints.Builder constraints = new CalendarConstraints.Builder();
        final List<CalendarConstraints.DateValidator> validators = new ArrayList<>();
        if (preference.getMinDate() != 0) {
            final long minDate = DateTimeUtils.toUtcDayStartMillis(preference.getMinDate());
            constraints.setStart(minDate);
            validators.add(DateValidatorPointForward.from(minDate));
            selection = Math.max(selection, minDate);
        }
        if (preference.getMaxDate() != 0 && preference.getMaxDate() != Long.MAX_VALUE) {
            final long maxDate = DateTimeUtils.toUtcDayStartMillis(preference.getMaxDate());
            constraints.setEnd(maxDate);
            validators.add(DateValidatorPointBackward.before(maxDate));
            selection = Math.min(selection, maxDate);
        }
        constraints.setValidator(CompositeDateValidator.allOf(validators));

        return MaterialDatePicker.Builder.datePicker()
            .setTitleText(preference.getTitle())
            .setSelection(selection)
            .setCalendarConstraints(constraints.build())
            .build();
    }
}
