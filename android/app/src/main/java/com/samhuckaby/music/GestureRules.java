package com.samhuckaby.music;

final class GestureRules {
    private static final float VERTICAL_BIAS=1.25f;
    private GestureRules(){}
    static boolean isDeliberateDownwardSwipe(float deltaX,float deltaY,float minimumDistance){return deltaY>=minimumDistance&&deltaY>=Math.abs(deltaX)*VERTICAL_BIAS;}
}
