package com.aditya.sendapptotv.remote;

/** Single in-flight replacement; coalesce while awaiting the TV's field-status echo. */
final class LiveEditor {
    static final class Edit {
        final long epoch;
        final String base,target,insert;
        final int start,end;
        Edit(long epoch,String base,String target,int start,int end,String insert){
            this.epoch=epoch;this.base=base;this.target=target;this.start=start;this.end=end;this.insert=insert;
        }
    }
    ImeField field=ImeField.empty();
    String desired="";
    Edit pending;
    boolean blocked;
    void reset(){field=ImeField.empty();desired="";pending=null;blocked=false;}
    void accept(ImeField next){
        if(next.revision<=field.revision)return;
        if(next.epoch!=field.epoch){
            field=next;desired=next.usable?next.value:"";pending=null;blocked=false;return;
        }
        if(!next.usable){field=next;desired="";pending=null;blocked=false;return;}
        if(blocked){field=next;return;}
        if(pending!=null){
            if(next.value.equals(pending.target)){pending=null;}
            else if(!next.value.equals(pending.base)){blocked=true;pending=null;desired="";}
        }else if(!next.value.equals(field.value)){
            if(!desired.equals(field.value)){blocked=true;desired="";}
            else desired=next.value;
        }
        field=next;
    }
    boolean live(){return field.usable&&!blocked;}
    boolean busy(){return live()&&(pending!=null||!desired.equals(field.value));}
    void change(String value){if(live()&&value.length()<=ImeField.MAX_TEXT)desired=value;}
    Edit next(){
        if(!live()||pending!=null||desired.equals(field.value))return null;
        String a=field.value,b=desired;
        int start=0,limit=Math.min(a.length(),b.length());
        while(start<limit&&a.charAt(start)==b.charAt(start))start++;
        while(start>0&&(!ImeField.boundary(a,start)||!ImeField.boundary(b,start)))start--;
        int ae=a.length(),be=b.length();
        while(ae>start&&be>start&&a.charAt(ae-1)==b.charAt(be-1)){ae--;be--;}
        while(!ImeField.boundary(a,ae)||!ImeField.boundary(b,be)){ae++;be++;}
        pending=new Edit(field.epoch,a,b,start,ae,b.substring(start,be));return pending;
    }
    void timeout(Edit edit){if(pending==edit){pending=null;blocked=true;desired="";}}
    void suspend(){if(pending!=null||busy()){pending=null;blocked=true;desired="";}}
}
