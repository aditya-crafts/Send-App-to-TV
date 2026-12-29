package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProblemReportTest {
    @Test public void defaultReportExcludesLogs() {
        String report=ProblemReport.build("  Slow install  ","3.0.6-preview","16",false,"private 192.168.1.23");
        assertTrue(report.contains("Slow install"));
        assertTrue(report.contains("3.0.6-preview"));
        assertTrue(report.contains("Android version: 16"));
        assertFalse(report.contains("192.168.1.23"));
        assertFalse(report.contains("Diagnostic logs"));
    }
    @Test public void explicitOptInIncludesLogs() {
        assertTrue(ProblemReport.build("Failed","3.0.6-preview","16",true,"connection error").contains("Diagnostic logs:\nconnection error"));
    }
    @Test public void missingLogsAreIdentified() {
        assertTrue(ProblemReport.build("Failed","3.0.6-preview","16",true,"").contains("No logs available."));
    }
    @Test(expected=IllegalArgumentException.class) public void emptyDescriptionRejected() {
        ProblemReport.build("  ","3.0.6-preview","16",false,"");
    }
}
