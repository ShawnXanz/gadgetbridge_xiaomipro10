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

import android.content.DialogInterface
import android.os.Bundle
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import nodomain.freeyourgadget.gadgetbridge.R
import nodomain.freeyourgadget.gadgetbridge.externalservices.wanderer.WandererService
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SetupServerConfirmationTest : TestBase() {
    class HostActivity : AppCompatActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            setTheme(R.style.GadgetbridgeTheme)
            super.onCreate(savedInstanceState)
        }
    }

    class TokenSheet : AbstractApiTokenSetupBottomSheet(
        R.layout.wanderer_bottomsheet_setup_wizard,
        R.id.wanderer_api_token,
        R.id.wanderer_server_name
    ) {
        val tokenSent = CountDownLatch(1)
        override val service = WandererService
        override fun validate(apiToken: String): String? = null
        override fun checkToken(apiToken: String): Pair<Boolean, String?> {
            tokenSent.countDown()
            return false to "refused"
        }

        override fun onTokenAccepted(apiToken: String) = Unit
    }

    private fun questions() = ShadowDialog.getShownDialogs().filterIsInstance<AlertDialog>().filter { it.isShowing }

    private fun answer(button: Int) {
        questions().single().getButton(button).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun saveFor(server: String) = TokenSheet().apply {
        val activity = Robolectric.buildActivity(HostActivity::class.java).setup().get()
        showNow(activity.supportFragmentManager, null)
        requireView().findViewById<EditText>(R.id.wanderer_server_name).setText(server)
        requireView().findViewById<EditText>(R.id.wanderer_api_token).setText("token")
        tapSave()
    }

    private fun TokenSheet.tapSave() = requireView().findViewById<Button>(R.id.save_button).performClick()

    /** The save button is disabled while the token is being sent and checked. */
    private fun TokenSheet.isSending() = !requireView().findViewById<Button>(R.id.save_button).isEnabled

    @Test
    fun aTokenGoesToAnHttpsServerAtOnce() {
        val sheet = saveFor("localhost:1")
        assertTrue(questions().isEmpty())
        assertTrue(sheet.tokenSent.await(10, TimeUnit.SECONDS))
    }

    @Test
    fun aTokenGoesToAnHttpServerOnlyOnceAccepted() {
        val sheet = saveFor("http://localhost:1")
        assertFalse(sheet.isSending())
        answer(DialogInterface.BUTTON_POSITIVE)
        assertTrue(sheet.tokenSent.await(10, TimeUnit.SECONDS))
    }

    @Test
    fun aRefusedHttpServerGetsNoToken() {
        val sheet = saveFor("http://localhost:1")
        answer(DialogInterface.BUTTON_NEGATIVE)
        assertTrue(questions().isEmpty())
        assertFalse(sheet.isSending())
        assertEquals(1, sheet.tokenSent.count)
    }

    @Test
    fun aSecondTapDoesNotAskTwice() {
        saveFor("http://localhost:1").tapSave()
        assertEquals(1, questions().size)
    }
}
