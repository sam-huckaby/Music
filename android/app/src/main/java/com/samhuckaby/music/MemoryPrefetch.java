package com.samhuckaby.music;

import android.media.MediaDataSource;
import android.util.Log;

import java.io.BufferedInputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class MemoryPrefetch {
    private static final String TAG="MemoryPrefetch";
    static final int MAX_BYTES=16*1024*1024;
    private static final int CHUNK_BYTES=64*1024;
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private Job job;
    private Ready ready;

    synchronized void start(String key,String url,int maxBytes){
        maxBytes=Math.max(0,Math.min(MAX_BYTES,maxBytes));
        if(maxBytes==0){cancelLocked();return;}
        if((ready!=null&&ready.key.equals(key))||(job!=null&&job.key.equals(key)))return;
        cancelLocked();
        Job next=new Job(key,url,maxBytes);
        job=next;
        executor.execute(()->download(next));
    }

    synchronized Source take(String key){
        Source source=null;
        if(ready!=null&&ready.key.equals(key)){source=ready.source;Log.d(TAG,"Consuming "+source.length()+" prefetched bytes");}
        else if(ready!=null)ready.source.close();
        ready=null;
        if(job!=null){job.cancel();job=null;}
        return source;
    }

    synchronized void cancel(){cancelLocked();}
    synchronized int retainedBytes(){return ready==null?0:ready.source.length();}
    synchronized boolean ready(String key){return ready!=null&&ready.key.equals(key);}
    void shutdown(){cancel();executor.shutdownNow();}

    private void download(Job expected){
        HttpURLConnection connection=null;
        Source source=null;
        try{
            connection=(HttpURLConnection)new URL(expected.url).openConnection();
            if(!expected.connect(connection))return;
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(20000);
            connection.setUseCaches(false);
            int status=connection.getResponseCode();
            if(status<200||status>=300)return;
            long declared=connection.getContentLengthLong();
            if(!PlaybackRules.prefetchSizeAllowed(declared)||declared>expected.maxBytes)return;
            ArrayList<byte[]> chunks=new ArrayList<>();
            int total=0;
            try(BufferedInputStream input=new BufferedInputStream(connection.getInputStream())){
                while(true){
                    byte[] chunk=new byte[CHUNK_BYTES];
                    int used=0;
                    while(used<chunk.length){
                        int count=input.read(chunk,used,chunk.length-used);
                        if(count<0)break;
                        used+=count;
                    }
                    if(used==0)break;
                    if(total>expected.maxBytes-used)return;
                    chunks.add(chunk);
                    total+=used;
                    if(used<chunk.length)break;
                    if(expected.cancelled())return;
                }
            }
            if(total==0||expected.cancelled())return;
            source=new Source(chunks.toArray(new byte[0][]),total);
            synchronized(this){
                if(job==expected&&!expected.cancelled()){
                    ready=new Ready(expected.key,source);
                    Log.d(TAG,"Ready with "+source.length()+" bytes");
                    source=null;
                    job=null;
                }
            }
        }catch(Exception ignored){}finally{
            if(connection!=null)connection.disconnect();
            if(source!=null)source.close();
            synchronized(this){if(job==expected)job=null;}
        }
    }

    private void cancelLocked(){
        if(job!=null){job.cancel();job=null;}
        if(ready!=null){ready.source.close();ready=null;}
    }

    private record Ready(String key,Source source){}

    private static final class Job {
        final String key,url;final int maxBytes;
        private boolean cancelled;
        private HttpURLConnection connection;
        Job(String key,String url,int maxBytes){this.key=key;this.url=url;this.maxBytes=maxBytes;}
        synchronized boolean connect(HttpURLConnection value){if(cancelled){value.disconnect();return false;}connection=value;return true;}
        synchronized boolean cancelled(){return cancelled;}
        synchronized void cancel(){cancelled=true;if(connection!=null)connection.disconnect();connection=null;}
    }

    static final class Source extends MediaDataSource {
        private byte[][] chunks;
        private final int size;
        Source(byte[][] chunks,int size){this.chunks=chunks;this.size=size;}
        int length(){return size;}
        @Override public synchronized int readAt(long position,byte[] buffer,int offset,int requested){
            if(chunks==null)throw new IllegalStateException("Prefetched audio is closed.");
            if(position<0)return -1;
            if(position>=size)return -1;
            int remaining=(int)Math.min(requested,size-position),copied=0;
            while(remaining>0){
                int chunkIndex=(int)(position/CHUNK_BYTES);
                int chunkOffset=(int)(position%CHUNK_BYTES);
                int count=Math.min(remaining,Math.min(chunks[chunkIndex].length-chunkOffset,size-(int)position));
                System.arraycopy(chunks[chunkIndex],chunkOffset,buffer,offset+copied,count);
                copied+=count;
                position+=count;
                remaining-=count;
            }
            return copied;
        }
        @Override public long getSize(){return size;}
        @Override public synchronized void close(){chunks=null;}
    }
}
