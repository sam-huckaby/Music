package com.samhuckaby.music;

import org.junit.Test;
import static org.junit.Assert.*;

public class FormatTest {
    @Test public void formatsDuration(){assertEquals("0:00",Format.time(Double.NaN));assertEquals("0:09",Format.time(9.9));assertEquals("61:01",Format.time(3661));}
    @Test public void normalizesServerAddress(){assertEquals("http://host:4533",Format.normalizeUrl(" http://host:4533/rest/// "));assertEquals("http://host",Format.normalizeUrl("http://host/"));}
    @Test public void validatesAbsoluteHttpAddresses(){assertNull(Format.serverUrlError("http://192.168.1.2:4533"));assertNull(Format.serverUrlError("https://music.example.com"));assertNotNull(Format.serverUrlError("music.example.com"));assertNotNull(Format.serverUrlError("ftp://music.example.com"));assertNotNull(Format.serverUrlError("http:///missing-host"));}
}
