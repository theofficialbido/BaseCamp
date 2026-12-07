// Ported from BudgetSync app/src/test/.../data/MerchantNameTest.kt.
package app.basecamp.budget

import org.junit.Assert.assertEquals
import org.junit.Test

class MerchantNameTest {
    @Test fun dropsKnownProcessorPrefixes() {
        assertEquals("Sample Cafe", MerchantName.clean("GEIDEA*SAMPLE CAFE"))
        assertEquals("Sample Cafe", MerchantName.clean("GEIDEAE*SAMPLE CAFE"))
        assertEquals("Talabat", MerchantName.clean("KASHIER*TALABAT"))
        assertEquals("Vodafone Cash", MerchantName.clean("PAYMOB*VODAFONE CASH"))
        assertEquals("Etisalat", MerchantName.clean("FAWRY*ETISALAT"))
        assertEquals("Shop Name", MerchantName.clean("Paymob*Shop Name"))
    }

    @Test fun dropsKnownProcessorPrefixesOnly() {
        assertEquals("Coffee Lab", MerchantName.clean("SQ *COFFEE LAB"))
    }

    @Test fun keepsMerchantPrefixesThatAreNotProcessors() {
        // an unknown prefix is usually the merchant itself, so both halves stay and the '*' becomes a space
        assertEquals("Uber Trip", MerchantName.clean("UBER*TRIP"))
        assertEquals("Netflix Com", MerchantName.clean("NETFLIX*COM"))
        assertEquals("Abcdefghijk Spotify", MerchantName.clean("ABCDEFGHIJK*SPOTIFY"))
        assertEquals("Amazon Prime", MerchantName.clean("Amazon*Prime"))
        assertEquals("Sample Cafe Cairo", MerchantName.clean("SAMPLE CAFE*CAIRO"))
    }

    @Test fun repeatedPrefixesAllGo() {
        assertEquals("Store", MerchantName.clean("PAYMOB*FAWRY*STORE"))
    }

    @Test fun keepsTextWhenNothingWouldBeLeft() {
        assertEquals("Geidea", MerchantName.clean("GEIDEA*"))
        assertEquals("Geidea", MerchantName.clean("*GEIDEA*"))
        assertEquals("", MerchantName.clean("   "))
        assertEquals("", MerchantName.clean(""))
        assertEquals("", MerchantName.clean("***"))
    }

    @Test fun collapsesWhitespace() {
        assertEquals("Sample Cafe Cairo", MerchantName.clean("  GEIDEA*DEUTSCH   REST\t CAIRO  "))
        assertEquals("Sample Cafe", MerchantName.clean("GEIDEA * DEUTSCH REST"))
    }

    @Test fun titleCasesShoutingWordsOnly() {
        assertEquals("Carrefour Maadi", MerchantName.clean("CARREFOUR MAADI"))
        assertEquals("iPhone case", MerchantName.clean("iPhone case"))
        assertEquals("Talabat", MerchantName.clean("Talabat"))
        assertEquals("Al-Ahly Club", MerchantName.clean("AL-AHLY CLUB"))
        assertEquals("Lunch with Sam", MerchantName.clean("Lunch with SAM"))
    }

    @Test fun keepsAcronymsAndCodes() {
        assertEquals("IPN from Sam Lee", MerchantName.clean("IPN from SAM LEE"))
        assertEquals("KFC Zamalek", MerchantName.clean("KFC ZAMALEK"))
        assertEquals("QNB ATM", MerchantName.clean("QNB ATM"))
        assertEquals("Store 24 B2B", MerchantName.clean("STORE 24 B2B"))
        assertEquals("H&M City Stars", MerchantName.clean("H&M CITY STARS"))
    }

    @Test fun leavesArabicAlone() {
        assertEquals("مطعم الشام", MerchantName.clean("مطعم   الشام"))
        assertEquals("مطعم", MerchantName.clean("GEIDEA*مطعم"))
    }

    @Test fun cleanIsStable() {
        listOf("GEIDEA*SAMPLE CAFE", "IPN from SAM", "SQ *COFFEE", "Talabat", "AL-AHLY").forEach {
            val once = MerchantName.clean(it)
            assertEquals(once, MerchantName.clean(once))
        }
    }

    @Test fun joinsMerchantAndDetailAroundAStar() {
        assertEquals("Uber Trip", MerchantName.clean("UBER*TRIP"))
        assertEquals("Uber Trip", MerchantName.clean("UBER *  TRIP"))
    }
}
