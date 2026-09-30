package com.samhuckaby.music;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class QueueManagerTest {
    private Models.Song song(String id){return new Models.Song(id,id);}
    @Test public void replacementBoundsHistoryAndUpcomingAroundSelection(){ArrayList<Models.Song> all=new ArrayList<>();for(int i=0;i<300;i++)all.add(song("s"+i));QueueManager q=new QueueManager();assertTrue(q.replace(all,50));assertEquals(20,q.index());assertEquals(221,q.songs().size());assertEquals("s30",q.songs().get(0).id);assertEquals("s50",q.current().id);}
    @Test public void appendStartsEmptyAndCapsUpcoming(){QueueManager q=new QueueManager();assertTrue(q.append(song("first")));assertEquals(0,q.index());for(int i=0;i<200;i++)assertTrue(q.append(song("s"+i)));assertFalse(q.append(song("full")));assertEquals(200,q.upcoming());}
    @Test public void activeAndFirstUpcomingCannotCrossBoundary(){QueueManager q=new QueueManager();q.replace(List.of(song("a"),song("b"),song("c")),0);assertFalse(q.remove(0));assertFalse(q.move(1,-1));assertTrue(q.move(2,-1));assertEquals("c",q.songs().get(1).id);}
    @Test public void advancingRetainsOnlyTwentyHistory(){ArrayList<Models.Song> all=new ArrayList<>();for(int i=0;i<50;i++)all.add(song("s"+i));QueueManager q=new QueueManager();q.replace(all,0);q.select(35);assertEquals(20,q.index());assertEquals("s15",q.songs().get(0).id);assertEquals("s35",q.current().id);}
    @Test public void revisionChangesOnlyForAcceptedMutations(){QueueManager q=new QueueManager();long initial=q.revision();assertFalse(q.remove(0));assertEquals(initial,q.revision());q.append(song("a"));long appended=q.revision();assertTrue(appended>initial);assertFalse(q.move(0,1));assertEquals(appended,q.revision());q.append(song("b"));assertTrue(q.remove(1));assertTrue(q.revision()>appended);}
    @Test public void sequentialAdvancementVisitsEveryQueuedSong(){QueueManager q=new QueueManager();q.replace(List.of(song("a"),song("b"),song("c")),0);assertEquals("a",q.current().id);assertTrue(q.next());assertEquals("b",q.current().id);assertTrue(q.next());assertEquals("c",q.current().id);assertFalse(q.next());assertEquals("c",q.current().id);}
    @Test public void repeatingMovesCompletedSongBehindUpcomingTracks(){QueueManager q=new QueueManager();q.replace(List.of(song("history"),song("a"),song("b"),song("c")),1);assertTrue(q.repeatCurrent());assertEquals(1,q.index());assertEquals("b",q.current().id);assertEquals(List.of("history","b","c","a"),q.songs().stream().map(song->song.id).toList());}
    @Test public void repeatingOneSongDoesNotDuplicateIt(){QueueManager q=new QueueManager();q.append(song("only"));assertTrue(q.repeatCurrent());assertEquals(1,q.songs().size());assertEquals("only",q.current().id);}
    @Test public void repeatingPreservesAFullUpcomingQueue(){QueueManager q=new QueueManager();q.append(song("current"));for(int i=0;i<QueueManager.MAX_UPCOMING;i++)assertTrue(q.append(song("s"+i)));assertTrue(q.repeatCurrent());assertEquals(QueueManager.MAX_UPCOMING,q.upcoming());assertEquals("s0",q.current().id);assertEquals("current",q.songs().get(q.songs().size()-1).id);}
}
