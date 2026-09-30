package com.samhuckaby.music;

import java.util.ArrayList;
import java.util.List;

final class QueueManager {
    static final int MAX_HISTORY=20,MAX_UPCOMING=200;
    private final ArrayList<Models.Song> songs=new ArrayList<>();
    private int index=-1;
    private long revision;
    List<Models.Song> songs(){return List.copyOf(songs);}
    int index(){return index;}
    long revision(){return revision;}
    Models.Song current(){return index>=0&&index<songs.size()?songs.get(index):null;}
    Models.Song nextSong(){return index>=0&&index+1<songs.size()?songs.get(index+1):null;}
    int upcoming(){return songs.size()-index-1;}
    boolean replace(List<Models.Song> source,int selected){if(source.isEmpty())return false;selected=Math.max(0,Math.min(selected,source.size()-1));int start=Math.max(0,selected-MAX_HISTORY),end=Math.min(source.size(),selected+MAX_UPCOMING+1);songs.clear();songs.addAll(source.subList(start,end));index=selected-start;revision++;return true;}
    boolean append(Models.Song song){if(upcoming()>=MAX_UPCOMING)return false;songs.add(song);if(index<0)index=0;revision++;return true;}
    boolean select(int target){if(target<0||target>=songs.size())return false;advance(target);return true;}
    boolean next(){if(index+1>=songs.size())return false;advance(index+1);return true;}
    boolean repeatCurrent(){if(index<0||index>=songs.size())return false;Models.Song completed=songs.remove(index);songs.add(completed);revision++;return true;}
    boolean previous(){if(index<=0)return false;index--;revision++;return true;}
    boolean remove(int at){if(at<=index||at>=songs.size())return false;songs.remove(at);revision++;return true;}
    boolean move(int at,int direction){int target=at+direction;if(at<=index||at>=songs.size()||target<=index||target>=songs.size())return false;Models.Song item=songs.remove(at);songs.add(target,item);revision++;return true;}
    void clear(){if(!songs.isEmpty()||index!=-1){songs.clear();index=-1;revision++;}}
    private void advance(int target){int remove=Math.max(0,target-MAX_HISTORY);if(remove>0){songs.subList(0,remove).clear();target-=remove;}index=target;revision++;}
}
