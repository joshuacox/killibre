package com.killibre.app

import com.killibre.app.data.AppOpsMode
import com.killibre.app.domain.AppOpsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppOpsParserTest {

    @Test
    fun parsesDeniedModesAcrossAndroidFormats() {
        assertEquals(
            AppOpsMode.DENIED,
            AppOpsParser.parseAppOpsOutput("PLAY_AUDIO: deny; time=+1m2s ago")
        )
        assertEquals(
            AppOpsMode.DENIED,
            AppOpsParser.parseAppOpsOutput("Uid mode: PLAY_AUDIO: deny")
        )
        assertEquals(
            AppOpsMode.DENIED,
            AppOpsParser.parseAppOpsOutput("PLAY_AUDIO: ignore")
        )
    }

    @Test
    fun parsesAllowedDefaultAndErrors() {
        assertEquals(
            AppOpsMode.ALLOWED,
            AppOpsParser.parseAppOpsOutput("PLAY_AUDIO: allow; time=+5m ago")
        )
        assertEquals(
            AppOpsMode.DEFAULT,
            AppOpsParser.parseAppOpsOutput("No operations.")
        )
        assertEquals(
            AppOpsMode.ERROR,
            AppOpsParser.parseAppOpsOutput("Error: Unknown package com.fake.app")
        )
        assertEquals(
            AppOpsMode.DENIED,
            AppOpsParser.parseAppOpsOutput("Uid mode: PLAY_AUDIO: deny\nNo operations.")
        )
        assertEquals(
            AppOpsMode.ALLOWED,
            AppOpsParser.parseAppOpsOutput("Uid mode: PLAY_AUDIO: allow\nNo operations.")
        )
    }

    @Test
    fun validatesPackageNamesStrictlyAgainstInjection() {
        assertTrue(AppOpsParser.isValidPackageName("com.freestylelibre3.app.us"))
        assertTrue(AppOpsParser.isValidPackageName("com.abbott.adc.freestyle.libre.us"))
        assertTrue(AppOpsParser.isValidPackageName("com.example.my_app2"))

        assertFalse(AppOpsParser.isValidPackageName(""))
        assertFalse(AppOpsParser.isValidPackageName("singleword"))
        assertFalse(AppOpsParser.isValidPackageName("com.libre; rm -rf /"))
        assertFalse(AppOpsParser.isValidPackageName("com.libre && id"))
        assertFalse(AppOpsParser.isValidPackageName("com.libre\$(whoami)"))
        assertFalse(AppOpsParser.isValidPackageName("com..libre"))
    }
}
