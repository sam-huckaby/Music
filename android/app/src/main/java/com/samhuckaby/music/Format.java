package com.samhuckaby.music;

import java.util.Locale;
import java.net.URI;

final class Format {
    private Format() {}
    static String time(double seconds){if(!Double.isFinite(seconds)||seconds<0)seconds=0;int s=(int)seconds;return String.format(Locale.US,"%d:%02d",s/60,s%60);}
    static String normalizeUrl(String value){return value.trim().replaceAll("/+$","").replaceAll("/rest$","");}
    static String serverUrlError(String value){try{URI uri=new URI(normalizeUrl(value));String scheme=uri.getScheme();if(!"http".equalsIgnoreCase(scheme)&&!"https".equalsIgnoreCase(scheme))return "Address must start with http:// or https://";if(uri.getHost()==null||uri.getHost().trim().isEmpty())return "Enter an absolute server address with a host";if(uri.getUserInfo()!=null)return "Do not include credentials in the server address";return null;}catch(Exception e){return "Enter a valid absolute server address";}}
}
