package com.samhuckaby.music;

import org.junit.Test;
import org.json.JSONObject;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class SubsonicTest {
    @Test public void buildsTokenAuthUrlAndNormalizesRest(){Models.Server s=new Models.Server("1","Home"," http://host:4533/rest/ ","listener","secret phrase",192);String url=Subsonic.urlWithSalt(s,"stream",Map.of("id","song 1","maxBitRate",192),"01020304");assertTrue(url.startsWith("http://host:4533/rest/stream.view?"));Map<String,String> q=query(url);assertEquals("listener",q.get("u"));assertEquals(Subsonic.md5("secret phrase01020304"),q.get("t"));assertEquals("1.16.1",q.get("v"));assertEquals("music",q.get("c"));assertEquals("song 1",q.get("id"));assertEquals("192",q.get("maxBitRate"));}
    @Test public void saltsProduceExpectedMd5(){assertEquals("5ebe2294ecd0e0f08eab7690d2a6ee69",Subsonic.md5("secret"));}
    @Test public void artworkIdentityIsStableAndContainsNoPassword(){Models.Server first=new Models.Server("server-id","Home","http://host:4533","listener","secret-one",null);Models.Server passwordChanged=new Models.Server("server-id","Home","http://host:4533/","listener","secret-two",null);String key=Subsonic.artworkKey(first,"cover-1",160);assertEquals(key,Subsonic.artworkKey(passwordChanged,"cover-1",160));assertFalse(key.contains("secret"));assertNotEquals(key,Subsonic.artworkKey(first,"cover-1",320));assertNotEquals(key,Subsonic.artworkKey(new Models.Server("server-id","Other","http://other","listener","secret-one",null),"cover-1",160));}
    @Test public void parsesSingletonArtistIndexAndSongCredits()throws Exception{JSONObject root=new JSONObject("{\"artists\":{\"index\":{\"artist\":{\"id\":\"a1\",\"name\":\"One\"}}}}");assertEquals("a1",Subsonic.parseArtists(root).get(0).id);Models.Song song=new Models.Song(new JSONObject("{\"id\":\"s1\",\"title\":\"Track\",\"artists\":{\"id\":\"a1\"},\"albumArtists\":{\"id\":\"a2\"},\"contributors\":{\"role\":\"composer\",\"artist\":{\"id\":\"a3\"}}}"));assertEquals(3,song.roles.size());assertEquals("Composer",song.roles.get(2).label());}
    @Test public void preservesPlaybackMetadata()throws Exception{Models.Song song=new Models.Song(new JSONObject("{\"id\":\"s1\",\"title\":\"Your Love Oh Lord\",\"suffix\":\"wma\",\"contentType\":\"audio/x-ms-wma\",\"bitRate\":128}"));assertEquals("wma",song.suffix);assertEquals("audio/x-ms-wma",song.contentType);assertEquals(128,song.bitRate);}
    @Test public void streamingMp3HasBoundedBitrateWithoutEstimatedLength(){Subsonic api=new Subsonic();Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",null);Map<String,String> q=query(api.stream(server,new Models.Song("song 1","Track"),PlaybackRules.Attempt.MP3_192_STREAM));assertEquals("song 1",q.get("id"));assertEquals("192",q.get("maxBitRate"));assertEquals("mp3",q.get("format"));assertFalse(q.containsKey("estimateContentLength"));api.shutdown();}
    @Test public void streamingMp3HonorsLowerServerLimit(){Subsonic api=new Subsonic();Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",96);Map<String,String> q=query(api.stream(server,new Models.Song("song 1","Track"),PlaybackRules.Attempt.MP3_128_STREAM));assertEquals("96",q.get("maxBitRate"));api.shutdown();}
    @Test public void originalStreamDoesNotRequestTranscoding(){Subsonic api=new Subsonic();Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",null);Map<String,String> q=query(api.stream(server,new Models.Song("song 1","Track"),PlaybackRules.Attempt.ORIGINAL_STREAM));assertEquals("song 1",q.get("id"));assertFalse(q.containsKey("maxBitRate"));assertFalse(q.containsKey("format"));assertFalse(q.containsKey("estimateContentLength"));api.shutdown();}
    private Map<String,String> query(String url){HashMap<String,String> out=new HashMap<>();String raw=URI.create(url).getRawQuery();for(String part:raw.split("&")){String[] p=part.split("=",2);out.put(URLDecoder.decode(p[0],StandardCharsets.UTF_8),URLDecoder.decode(p[1],StandardCharsets.UTF_8));}return out;}
}
