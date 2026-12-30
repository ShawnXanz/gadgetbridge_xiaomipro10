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
package nodomain.freeyourgadget.gadgetbridge.externalservices

import android.app.Dialog
import android.os.Bundle
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import nodomain.freeyourgadget.gadgetbridge.R

/**
 * A service's setup form. It opens fully expanded: a bottom sheet otherwise opens at its peek
 * height, which on a small screen cuts the form off above its button.
 */
abstract class ExternalServiceSetupBottomSheet : BottomSheetDialogFragment() {
    private var confirmation: Dialog? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog =
        (super.onCreateDialog(savedInstanceState) as BottomSheetDialog).apply {
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
        }

    /**
     * Runs [proceed] when [server] can be sent credentials: at once over https, and once the user
     * has accepted the risk over http.
     */
    protected fun confirmServer(server: String, proceed: () -> Unit) {
        if (!isUnencrypted(server)) {
            proceed()
            return
        }
        // A second tap on the button can arrive before the question covers it.
        if (confirmation?.isShowing == true) return
        confirmation = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.warning)
            .setMessage(R.string.service_setup_unencrypted_warning)
            .setPositiveButton(R.string.zip_backup_restore_continue) { _, _ -> proceed() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    override fun onDestroyView() {
        confirmation?.dismiss()
        confirmation = null
        super.onDestroyView()
    }
}
