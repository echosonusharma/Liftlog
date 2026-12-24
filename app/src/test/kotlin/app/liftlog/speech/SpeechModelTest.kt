package app.liftlog.speech

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechModelTest {
    @Test fun `english locale is kept, others fall back to US English`() {
        assertEquals("en-IN", preferredLanguage(Locale.forLanguageTag("en-IN")))
        assertEquals("en-GB", preferredLanguage(Locale.forLanguageTag("en-GB-u-mu-celsius")))
        assertEquals("en-US", preferredLanguage(Locale.forLanguageTag("en")))
        assertEquals("en-US", preferredLanguage(Locale.forLanguageTag("de-DE")))
    }

    @Test fun `picks the model that works soonest`() {
        assertEquals("en-GB" to SpeechModel.Available, chooseModel("en-GB", listOf("en-US", "en-GB"), emptyList(), emptyList()))
        assertEquals("en-US" to SpeechModel.Available, chooseModel("en-GB", listOf("en-US"), emptyList(), listOf("en-GB")))
        assertEquals("en-GB" to SpeechModel.Downloading(), chooseModel("en-GB", emptyList(), listOf("en-GB"), listOf("en-US")))
        assertEquals("en_US" to SpeechModel.Downloadable(), chooseModel("en-GB", emptyList(), emptyList(), listOf("de-DE", "en_US")))
        assertEquals("en-GB" to SpeechModel.Unsupported, chooseModel("en-GB", listOf("de-DE"), emptyList(), emptyList()))
    }
}
