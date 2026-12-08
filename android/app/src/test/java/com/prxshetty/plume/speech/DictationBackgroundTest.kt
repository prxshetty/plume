package com.prxshetty.plume.speech

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The decisions behind a dictation that keeps recording when the keyboard hides or the app changes. */
class DictationBackgroundTest {
    @Test fun aTapWhileTranscribingStartsTheNextDictationNormally() {
        assertTrue(transcribingTapStartsDictation(returnedFromHide = false))
    }

    @Test fun aTapWhileTranscribingAfterAHideOnlyChecksTheTranscript() {
        assertFalse(transcribingTapStartsDictation(returnedFromHide = true))
    }

    @Test fun aTranscriptAlwaysGoesIntoItsOwnField() {
        assertTrue(mayPasteTranscript(ownField = true, returnedFromHide = false, sameApp = false,
            connected = false, secure = true))
    }

    @Test fun aBackgroundDictationCanGoIntoTheCurrentFieldOfTheSameApp() {
        assertTrue(mayPasteTranscript(ownField = false, returnedFromHide = true, sameApp = true,
            connected = true, secure = false))
    }

    @Test fun aBackgroundDictationNeverGoesIntoAnotherApp() {
        assertFalse(mayPasteTranscript(ownField = false, returnedFromHide = true, sameApp = false,
            connected = true, secure = false))
    }

    @Test fun aBackgroundDictationNeverGoesIntoAPasswordField() {
        assertFalse(mayPasteTranscript(ownField = false, returnedFromHide = true, sameApp = true,
            connected = true, secure = true))
    }

    @Test fun aBackgroundDictationNeedsAConnectedField() {
        assertFalse(mayPasteTranscript(ownField = false, returnedFromHide = true, sameApp = true,
            connected = false, secure = false))
    }

    @Test fun aDictationThatNeverHidStillUsesOnlyItsOwnField() {
        assertFalse(mayPasteTranscript(ownField = false, returnedFromHide = false, sameApp = true,
            connected = true, secure = false))
    }
}
