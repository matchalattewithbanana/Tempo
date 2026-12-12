package me.avinas.tempo.ui.navigation

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistRouteTest {
    @Test
    fun artistNameSurvivesOneQueryDecode() {
        for (name in listOf("A+B", "100%", "The Marías", "A/B & C?", "%2B")) {
            val route = Uri.parse(Screen.ArtistDetails.createRouteByName(name))
            assertEquals(name, route.getQueryParameter("artistName"))
        }
    }
}
