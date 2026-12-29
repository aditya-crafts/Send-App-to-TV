package com.aditya.sendapptotv;

/** Formats reports locally. Diagnostic logs require explicit opt-in. */
final class ProblemReport {
    private ProblemReport() {}
    static String build(String description,String version,String androidVersion,boolean includeLogs,String logs) {
        if(description==null||description.trim().isEmpty())throw new IllegalArgumentException("Describe the problem first.");
        String report="Send App to TV — Problem report\nApp version: "+version+"\nAndroid version: "+androidVersion+"\n\nProblem:\n"+description.trim();
        if(includeLogs)report+="\n\nDiagnostic logs:\n"+(logs==null||logs.isEmpty()?"No logs available.":logs);
        return report;
    }
}
