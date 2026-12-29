package com.aditya.sendapptotv;

/** Thread-safe task status. Bytes measure the named phase, never package-manager completion. */
final class TransferProgress {
    enum Result { ACTIVE, SUCCESS, FAILED, CANCELLED }

    static final class Snapshot {
        final boolean install;
        final int item, count, completed;
        final String name, phase;
        final long bytes, total;
        final Result result;
        Snapshot(boolean install, int item, int count, int completed, String name,
                 String phase, long bytes, long total, Result result) {
            this.install=install; this.item=item; this.count=count; this.completed=completed;
            this.name=name; this.phase=phase; this.bytes=bytes; this.total=total; this.result=result;
        }
        boolean active(){return result==Result.ACTIVE;}
        boolean measurable(){return active()&&total>0;}
        int percent(){return total<=0?0:(int)Math.min(100,Math.floor(bytes*100.0/total));}
        String resultTitle(){
            if(result==Result.SUCCESS)return install?"Installation successful":"File transfer successful";
            if(result==Result.CANCELLED)return install?"Installation cancelled":"Transfer cancelled";
            return install?"Installation failed / not confirmed":"Transfer failed / not confirmed";
        }
    }

    private final boolean install;
    private final int count;
    private int item, completed;
    private String name="", phase="Preparing…";
    private long bytes, total;
    private Result result=Result.ACTIVE;

    TransferProgress(boolean install,int count){
        if(count<1)throw new IllegalArgumentException("No items selected.");
        this.install=install;this.count=count;
    }
    synchronized void item(String name){
        if(!active()||item!=completed||item>=count)throw new IllegalStateException("Invalid item transition");
        item++;this.name=name;phase="Preparing…";bytes=total=0;
    }
    synchronized void phase(String phase,long bytes,long total){
        if(!active())return;
        this.phase=phase;this.total=Math.max(0,total);
        this.bytes=this.total==0?0:Math.max(0,Math.min(bytes,this.total));
    }
    synchronized void bytes(long bytes){
        if(active()&&total>0)this.bytes=Math.max(this.bytes,Math.min(bytes,total));
    }
    synchronized void itemDone(){
        if(!active()||item!=completed+1)throw new IllegalStateException("Invalid completed item");
        completed++;
    }
    synchronized void success(){
        if(!active()||completed!=count)throw new IllegalStateException("Transfer not confirmed");
        result=Result.SUCCESS;phase="All "+count+" item(s) confirmed by TV.";bytes=total=0;
    }
    synchronized void failed(boolean cancelled,String reason){
        if(!active())return;
        result=cancelled?Result.CANCELLED:Result.FAILED;
        phase=reason;bytes=total=0;
    }
    private boolean active(){return result==Result.ACTIVE;}
    synchronized Snapshot snapshot(){return new Snapshot(install,item,count,completed,name,phase,bytes,total,result);}
}
