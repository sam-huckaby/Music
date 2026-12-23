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
    @Test public void offsetStreamRequestsWholeSecondsAndHonorsBitrateLimit(){
        Subsonic api=new Subsonic();
        try {
            Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",96);
            Map<String,String> q=query(api.stream(server,new Models.Song("song","Track"),PlaybackRules.Attempt.MP3_192_STREAM,2379471));
            assertEquals("2379",q.get("timeOffset"));
            assertEquals("mp3",q.get("format"));
            assertEquals("96",q.get("maxBitRate"));
            assertFalse(q.containsKey("estimateContentLength"));
        } finally {api.shutdown();}
    }
    @Test public void offsetOriginalStreamForcesTranscodingSoServerDoesNotIgnoreSeek(){
        Subsonic api=new Subsonic();
        try {
            Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",null);
            Map<String,String> q=query(api.stream(server,new Models.Song("song","Track"),PlaybackRules.Attempt.ORIGINAL_STREAM,600000));
            assertEquals("600",q.get("timeOffset"));
            assertEquals("mp3",q.get("format"));
            assertEquals("192",q.get("maxBitRate"));
        } finally {api.shutdown();}
    }
    @Test public void buildsTokenAuthUrlAndNormalizesRest(){Models.Server s=new Models.Server("1","Home"," http://host:4533/rest/ ","listener","secret phrase",192);String url=Subsonic.urlWithSalt(s,"stream",Map.of("id","song 1","maxBitRate",192),"01020304");assertTrue(url.startsWith("http://host:4533/rest/stream.view?"));Map<String,String> q=query(url);assertEquals("listener",q.get("u"));assertEquals(Subsonic.md5("secret phrase01020304"),q.get("t"));assertEquals("1.16.1",q.get("v"));assertEquals("music",q.get("c"));assertEquals("song 1",q.get("id"));assertEquals("192",q.get("maxBitRate"));}
    @Test public void saltsProduceExpectedMd5(){assertEquals("5ebe2294ecd0e0f08eab7690d2a6ee69",Subsonic.md5("secret"));}
    @Test public void artworkIdentityIsStableAndContainsNoPassword(){Models.Server first=new Models.Server("server-id","Home","http://host:4533","listener","secret-one",null);Models.Server passwordChanged=new Models.Server("server-id","Home","http://host:4533/","listener","secret-two",null);String key=Subsonic.artworkKey(first,"cover-1",160);assertEquals(key,Subsonic.artworkKey(passwordChanged,"cover-1",160));assertFalse(key.contains("secret"));assertNotEquals(key,Subsonic.artworkKey(first,"cover-1",320));assertNotEquals(key,Subsonic.artworkKey(new Models.Server("server-id","Other","http://other","listener","secret-one",null),"cover-1",160));}
    @Test public void parsesSingletonArtistIndexAndSongCredits()throws Exception{JSONObject root=new JSONObject("{\"artists\":{\"index\":{\"artist\":{\"id\":\"a1\",\"name\":\"One\"}}}}");assertEquals("a1",Subsonic.parseArtists(root).get(0).id);Models.Song song=new Models.Song(new JSONObject("{\"id\":\"s1\",\"title\":\"Track\",\"artists\":{\"id\":\"a1\"},\"albumArtists\":{\"id\":\"a2\"},\"contributors\":{\"role\":\"composer\",\"artist\":{\"id\":\"a3\"}}}"));assertEquals(3,song.roles.size());assertEquals("Composer",song.roles.get(2).label());}
    @Test public void preservesPlaybackMetadata()throws Exception{Models.Song song=new Models.Song(new JSONObject("{\"id\":\"s1\",\"title\":\"Your Love Oh Lord\",\"suffix\":\"wma\",\"contentType\":\"audio/x-ms-wma\",\"bitRate\":128}"));assertEquals("wma",song.suffix);assertEquals("audio/x-ms-wma",song.contentType);assertEquals(128,song.bitRate);}
    @Test public void preservesSongGenreForOfflineMetadata()throws Exception{Models.Song song=new Models.Song(new JSONObject("{\"id\":\"s1\",\"title\":\"Track\",\"genre\":\"Neo Soul\"}"));assertEquals("Neo Soul",new Models.Song(song.json()).genre);}
    @Test public void parsesGenreAndGenreDetailResponses()throws Exception{JSONObject genres=new JSONObject("{\"genres\":{\"genre\":{\"value\":\"Jazz\",\"songCount\":12,\"albumCount\":3}}}");assertEquals("Jazz",Subsonic.parseGenres(genres).get(0).name);JSONObject albums=new JSONObject("{\"albumList2\":{\"album\":{\"id\":\"a1\",\"name\":\"Blue\",\"genre\":\"Jazz\"}}}");assertEquals("a1",Subsonic.parseAlbumList(albums).get(0).id);JSONObject songs=new JSONObject("{\"songsByGenre\":{\"song\":{\"id\":\"s1\",\"title\":\"Blue\",\"genre\":\"Jazz\"}}}");assertEquals("s1",Subsonic.parseSongsByGenre(songs).get(0).id);}
    @Test public void parsesDedicatedAudiobookIndexes()throws Exception{JSONObject root=new JSONObject("{\"audiobooks\":{\"album\":{\"id\":\"b1\",\"name\":\"Book\"}},\"audiobookAuthors\":{\"author\":{\"id\":\"au1\",\"name\":\"Writer\",\"albumCount\":2}},\"audiobookGenres\":{\"genre\":{\"value\":\"__audiobook_uncategorized__\",\"name\":\"Uncategorized\",\"albumCount\":3,\"songCount\":20}}}");assertEquals("b1",Subsonic.parseAudiobooks(root).get(0).id);assertEquals("au1",Subsonic.parseAudiobookAuthors(root).get(0).id);Models.Genre genre=Subsonic.parseAudiobookGenres(root).get(0);assertEquals("__audiobook_uncategorized__",genre.value);assertEquals("Uncategorized",genre.name);assertEquals(3,genre.albumCount);}
    @Test public void parsesAudiobookDetailAuthorAndProgress()throws Exception{JSONObject detail=new JSONObject("{\"audiobook\":{\"id\":\"b1\",\"name\":\"Book\",\"song\":[{\"id\":\"c1\",\"title\":\"One\",\"track\":1},{\"id\":\"c2\",\"title\":\"Two\",\"track\":2}]}}");Models.Album book=Subsonic.parseAudiobook(detail);assertEquals(2,book.songs.size());assertEquals("c2",book.songs.get(1).id);Subsonic.ArtistResult author=Subsonic.parseAudiobookAuthor(new JSONObject("{\"audiobookAuthor\":{\"id\":\"au1\",\"name\":\"Writer\",\"album\":{\"id\":\"b1\",\"name\":\"Book\"}}}"));assertEquals("Writer",author.artist().name);assertEquals(1,author.albums().size());Models.AudiobookProgress progress=Subsonic.parseAudiobookProgress(new JSONObject("{\"audiobookProgress\":{\"albumId\":\"b1\",\"trackId\":\"c2\",\"positionMs\":12345,\"completed\":false}}"));assertEquals("c2",progress.trackId());assertEquals(12345,progress.positionMs());}
    @Test public void audiobookStreamHonorsServerBitrate(){Subsonic api=new Subsonic();Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",128);Map<String,String> q=query(api.audiobookStream(server,new Models.Song("chapter-1","Chapter")));assertEquals("chapter-1",q.get("id"));assertEquals("128",q.get("maxBitRate"));api.shutdown();}
    @Test public void streamingMp3HasBoundedBitrateWithoutEstimatedLength(){Subsonic api=new Subsonic();Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",null);Map<String,String> q=query(api.stream(server,new Models.Song("song 1","Track"),PlaybackRules.Attempt.MP3_192_STREAM));assertEquals("song 1",q.get("id"));assertEquals("192",q.get("maxBitRate"));assertEquals("mp3",q.get("format"));assertFalse(q.containsKey("estimateContentLength"));api.shutdown();}
    @Test public void streamingMp3HonorsLowerServerLimit(){Subsonic api=new Subsonic();Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",96);Map<String,String> q=query(api.stream(server,new Models.Song("song 1","Track"),PlaybackRules.Attempt.MP3_128_STREAM));assertEquals("96",q.get("maxBitRate"));api.shutdown();}
    @Test public void originalStreamDoesNotRequestTranscoding(){Subsonic api=new Subsonic();Models.Server server=new Models.Server("1","Home","http://host:4533","listener","secret",null);Map<String,String> q=query(api.stream(server,new Models.Song("song 1","Track"),PlaybackRules.Attempt.ORIGINAL_STREAM));assertEquals("song 1",q.get("id"));assertFalse(q.containsKey("maxBitRate"));assertFalse(q.containsKey("format"));assertFalse(q.containsKey("estimateContentLength"));api.shutdown();}
    @Test public void offlineIdentityIgnoresPasswordButSeparatesLibraries(){Models.Server first=new Models.Server("profile","Home","http://host:4533","listener","one",null);Models.Server passwordChanged=new Models.Server("profile","Home","http://host:4533/","listener","two",null);Models.Server accountChanged=new Models.Server("profile","Home","http://host:4533","other","one",null);assertEquals(OfflineStore.serverKey(first),OfflineStore.serverKey(passwordChanged));assertNotEquals(OfflineStore.serverKey(first),OfflineStore.serverKey(accountChanged));assertFalse(OfflineStore.serverKey(first).contains("one"));}
    @Test public void songAndAlbumMetadataRoundTripForOfflineCatalog()throws Exception{Models.Song song=new Models.Song(new JSONObject("{\"id\":\"s1\",\"title\":\"Track\",\"album\":\"Record\",\"albumId\":\"a1\",\"artist\":\"Artist\",\"artistId\":\"ar1\",\"coverArt\":\"c1\",\"duration\":123,\"track\":2}"));Models.Song restored=new Models.Song(song.json());assertEquals(song.id,restored.id);assertEquals(song.albumId,restored.albumId);assertEquals(song.track,restored.track);Models.Album album=new Models.Album(new JSONObject("{\"id\":\"a1\",\"name\":\"Record\",\"artist\":\"Artist\",\"artistId\":\"ar1\",\"coverArt\":\"c1\",\"songCount\":9}"));Models.Album restoredAlbum=new Models.Album(album.json());assertEquals(album.id,restoredAlbum.id);assertEquals(album.songCount,restoredAlbum.songCount);}
    private Map<String,String> query(String url){HashMap<String,String> out=new HashMap<>();String raw=URI.create(url).getRawQuery();for(String part:raw.split("&")){String[] p=part.split("=",2);out.put(URLDecoder.decode(p[0],StandardCharsets.UTF_8),URLDecoder.decode(p[1],StandardCharsets.UTF_8));}return out;}
}
