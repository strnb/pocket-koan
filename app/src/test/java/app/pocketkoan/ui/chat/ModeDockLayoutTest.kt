package app.pocketkoan.ui.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ModeDockLayoutTest {

    @Test
    fun a360dpPhoneLeavesTheChipRoomOnTheLeftOfTheDock() {
        // 360 dp screen minus 12 dp padding on both sides = 336 dp content row.
        // The dock can use 336 - 88 = 248 dp; at 1.0x the two compact capsules take
        // about 205 dp, so everything stays on one line with a ~125 dp model chip.
        assertThat(modeDockMaxWidth(336f)).isEqualTo(248f)
    }

    @Test
    fun a411dpPhoneGivesTheDockMoreRoom() {
        // 411 dp screen, 387 dp content: 299 dp for the dock, chip keeps at least 88 dp.
        assertThat(modeDockMaxWidth(387f)).isEqualTo(299f)
    }

    @Test
    fun aTinyRowNeverGivesTheDockANegativeMaximum() {
        assertThat(modeDockMaxWidth(60f)).isEqualTo(0f)
        assertThat(modeDockMaxWidth(0f)).isEqualTo(0f)
    }
}
