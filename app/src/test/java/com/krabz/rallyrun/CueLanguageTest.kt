package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class CueLanguageTest {
    @Test fun easyBendWording() {
        assertEquals("Easy left", CueLanguage.phrase(BendCue(100.0,"Left","Gentle left curve"),true))
    }
    @Test fun linksNearbyOppositeBends() {
        assertEquals("Easy left, into right bend", CueLanguage.phrase(BendCue(100.0,"Left","Gentle left curve"),true,BendCue(280.0,"Right","Right bend")))
    }
    @Test fun preservesExactRoundaboutInstruction() {
        val cue = BendCue(100.0,"Right","Roundabout: take the 3rd exit","roundabout")
        assertEquals(cue.message, CueLanguage.phrase(cue,true))
    }
    @Test fun plainStyleIsUnchanged() {
        val cue = BendCue(100.0,"Left","Gentle left curve")
        assertEquals(cue.message, CueLanguage.phrase(cue,false))
    }
    @Test fun doesNotLinkDistantOrSameDirectionCues() {
        val cue = BendCue(100.0,"Left","Gentle left curve")
        assertEquals("Easy left", CueLanguage.phrase(cue,true,BendCue(900.0,"Right")))
        assertEquals("Easy left", CueLanguage.phrase(cue,true,BendCue(280.0,"Left")))
    }
    @Test fun junctionIsNotRatedAsACorner() {
        assertEquals("Junction, turn left", CueLanguage.phrase(BendCue(100.0,"Left","Turn left","maneuver"),true))
    }
}