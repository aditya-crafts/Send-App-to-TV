package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.*;
public class FeedbackFormTest {
    @Test public void bugLogsRequireOptIn(){ FeedbackForm f=new FeedbackForm(true,"Slow","3.1","16",false,"private");assertEquals("bug_reports",f.collection());assertEquals("",f.logs);assertFalse(f.includeLogs); }
    @Test public void featureNeverContainsLogs(){ FeedbackForm f=new FeedbackForm(false,"Idea","3.1","16",true,"private");assertEquals("feature_requests",f.collection());assertEquals("",f.logs);assertFalse(f.includeLogs); }
    @Test public void optedInLogsIncluded(){ FeedbackForm f=new FeedbackForm(true,"Failure","3.1","16",true,"log");assertEquals("log",f.logs);assertTrue(f.includeLogs); }
    @Test public void boundedLogs(){ String s=new String(new char[20010]).replace('\0','x')+"tail";FeedbackForm f=new FeedbackForm(true,"Failure","3.1","16",true,s);assertEquals(20000,f.logs.length());assertTrue(f.logs.endsWith("tail")); }
    @Test(expected=IllegalArgumentException.class) public void blankDescriptionRejected(){new FeedbackForm(true,"  ","3.1","16",false,"");}
    @Test(expected=IllegalArgumentException.class) public void oversizedDescriptionRejected(){new FeedbackForm(false,new String(new char[4001]).replace('\0','x'),"3.1","16",false,"");}
}
