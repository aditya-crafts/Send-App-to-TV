package com.aditya.sendapptotv;

/** Data sent only after explicit submission. Feature suggestions never carry logs. */
final class FeedbackForm {
    static final int MAX_DESCRIPTION=4000, MAX_LOGS=20000;
    final boolean bug;
    final String description, version, androidVersion, logs;
    final boolean includeLogs;
    FeedbackForm(boolean bug,String description,String version,String androidVersion,boolean includeLogs,String logs) {
        this.bug=bug;
        this.description=description==null?"":description.trim();
        if(this.description.isEmpty()||this.description.length()>MAX_DESCRIPTION)throw new IllegalArgumentException("Enter a description of 1–4000 characters.");
        this.version=version;this.androidVersion=androidVersion;
        this.includeLogs=bug&&includeLogs;
        String source=this.includeLogs&&logs!=null?logs:"";
        int start=Math.max(0,source.length()-MAX_LOGS);
        if(start>0&&Character.isLowSurrogate(source.charAt(start)))start++;
        this.logs=source.substring(start);
    }
    String collection(){return bug?"bug_reports":"feature_requests";}
}
