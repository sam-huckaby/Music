package com.samhuckaby.music;

import java.util.Locale;

final class PlaybackRules {
    enum Profile{ECHO_SHOW_5,META_PORTAL,GENERIC}
    enum Attempt{ORIGINAL_STREAM,MP3_192_STREAM,MP3_128_STREAM;
        Integer bitRate(){return this==MP3_192_STREAM?192:this==MP3_128_STREAM?128:null;}
    }
    static final class Attempts {
        private final Attempt[] plan;private int index;
        Attempts(Profile profile){plan=profile==Profile.GENERIC?new Attempt[]{Attempt.ORIGINAL_STREAM,Attempt.MP3_192_STREAM,Attempt.MP3_128_STREAM}:new Attempt[]{Attempt.MP3_192_STREAM,Attempt.MP3_128_STREAM};}
        Attempt current(){return plan[index];}
        Attempt first(){return plan[0];}
        boolean retryAfterFailure(){if(index+1>=plan.length)return false;index++;return true;}
    }
    private PlaybackRules(){}
    static Profile profile(String manufacturer,String model,String device,int sdk){String maker=clean(manufacturer),product=clean(model),code=clean(device);if(sdk==30&&"amzn".equals(maker)&&"echo show 5".equals(product)&&"checkers".equals(code))return Profile.ECHO_SHOW_5;if(sdk==28&&"facebook".equals(maker)&&"portal".equals(product)&&"aloha".equals(code))return Profile.META_PORTAL;return Profile.GENERIC;}
    private static String clean(String value){return value==null?"":value.trim().toLowerCase(Locale.US);}
    static int retryDelayMs(int round){return round<=1?1000:round==2?2000:round==3?5000:10000;}
    static boolean prefetchSizeAllowed(long bytes){return bytes<=0||bytes<=MemoryPrefetch.MAX_BYTES;}
    static int scrobbleThresholdMs(int durationMs){return durationMs>0?Math.min(240000,durationMs/2):240000;}
    static int clampSeek(int requested,int durationMs){return Math.max(0,Math.min(requested,Math.max(0,durationMs)));}
    static boolean knownIncompatible(String suffix,String contentType){
        String extension=suffix==null?"":suffix.trim().toLowerCase(Locale.US);
        if(extension.startsWith("."))extension=extension.substring(1);
        if(extension.equals("wma")||extension.equals("asf"))return true;
        String mime=contentType==null?"":contentType.toLowerCase(Locale.US).split(";",2)[0].trim();
        return mime.equals("audio/wma")||mime.contains("ms-wma")||mime.contains("ms-asf")||mime.equals("application/vnd.ms-asf");
    }
}
