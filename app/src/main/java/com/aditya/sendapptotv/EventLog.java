package com.aditya.sendapptotv;
import java.text.SimpleDateFormat;
import java.util.*;
final class EventLog {
    private final StringBuilder log=new StringBuilder();
    synchronized void add(String message){log.append(new SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date())).append("  ").append(message).append('\n');if(log.length()>100000)log.delete(0,log.length()-100000);}
    synchronized String text(){return log.toString();}
    synchronized void clear(){log.setLength(0);}
}
