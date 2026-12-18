package com.jebkhata.app.data

import com.jebkhata.app.data.LinkStep.ALREADY_LINKED
import com.jebkhata.app.data.LinkStep.ASK
import com.jebkhata.app.data.LinkStep.DOWNLOAD
import com.jebkhata.app.data.LinkStep.UPLOAD_LOCAL
import com.jebkhata.app.data.LinkStep.WIPE_AND_DOWNLOAD
import com.jebkhata.app.data.LinkStep.WIPE_AND_START
import org.junit.Assert.assertEquals
import org.junit.Test

/** What happens to the phone's data when someone signs in. Every combination. */
class LinkPlanTest {
    private fun plan(owner: String?, local: Boolean, online: Boolean) = LinkPlan.decide(owner, "me", local, online)

    @Test fun samePersonAgain_keepsEverything() {
        for (local in listOf(true, false)) for (online in listOf(true, false)) {
            assertEquals(ALREADY_LINKED, plan("me", local, online))
        }
    }

    @Test fun anotherAccountsData_isNeverKeptOrUploaded() {
        for (other in listOf("someone-else", LinkPlan.PREVIOUS_ACCOUNT)) for (local in listOf(true, false)) {
            assertEquals(WIPE_AND_DOWNLOAD, plan(other, local, online = true))
            assertEquals(WIPE_AND_START, plan(other, local, online = false))
        }
    }

    @Test fun nobodysData_newPhoneGetsTheAccount() = assertEquals(DOWNLOAD, plan(null, local = false, online = true))

    @Test fun nobodysData_bothHaveEntries_userChooses() = assertEquals(ASK, plan(null, local = true, online = true))

    @Test fun nobodysData_newAccount_takesThePhonesEntries() {
        assertEquals(UPLOAD_LOCAL, plan(null, local = true, online = false))
        assertEquals(UPLOAD_LOCAL, plan(null, local = false, online = false))
    }
}
