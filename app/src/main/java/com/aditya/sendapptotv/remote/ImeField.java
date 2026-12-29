package com.aditya.sendapptotv.remote;

/** Immutable transient TV editor state. No text is retained in preferences or logs. */
final class ImeField {
    static final int MAX_TEXT=4000;
    final long epoch,revision,show;
    final int editor,counter,start,end;
    final boolean focused,usable;
    final String value;
    ImeField(long epoch,long revision,long show,int editor,int counter,boolean focused,boolean usable,String value,int start,int end){
        this.epoch=epoch;this.revision=revision;this.show=show;this.editor=editor;this.counter=counter;
        this.focused=focused;this.usable=usable;this.value=value;this.start=start;this.end=end;
    }
    static ImeField empty(){return new ImeField(0,0,0,0,0,false,false,"",0,0);}
    static boolean boundary(String s,int pos){
        return pos>=0&&pos<=s.length()&&(pos==0||pos==s.length()||!Character.isHighSurrogate(s.charAt(pos-1))||!Character.isLowSurrogate(s.charAt(pos)));
    }
    static boolean valid(String s,int a,int b){return s.length()<=MAX_TEXT&&boundary(s,a)&&boundary(s,b);}
}
