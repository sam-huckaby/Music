package com.samhuckaby.music;

import org.junit.Test;
import static org.junit.Assert.*;

public class GestureRulesTest {
    @Test public void acceptsDeliberateDownwardMotion(){assertTrue(GestureRules.isDeliberateDownwardSwipe(10,90,72));}
    @Test public void rejectsMotionBelowThreshold(){assertFalse(GestureRules.isDeliberateDownwardSwipe(0,71.99f,72));}
    @Test public void rejectsPredominantlyHorizontalMotion(){assertFalse(GestureRules.isDeliberateDownwardSwipe(80,90,72));}
    @Test public void rejectsUpwardMotion(){assertFalse(GestureRules.isDeliberateDownwardSwipe(0,-100,72));}
    @Test public void includesDistanceAndDirectionBoundaries(){assertTrue(GestureRules.isDeliberateDownwardSwipe(0,72,72));assertTrue(GestureRules.isDeliberateDownwardSwipe(80,100,72));assertFalse(GestureRules.isDeliberateDownwardSwipe(80.01f,100,72));}
}
