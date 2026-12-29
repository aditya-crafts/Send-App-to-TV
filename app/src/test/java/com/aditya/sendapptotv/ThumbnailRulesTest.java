package com.aditya.sendapptotv;
import org.junit.Test;
import static org.junit.Assert.*;
public class ThumbnailRulesTest {
    @Test public void baseApkWinsOverOtherArchiveEntries() {
        assertTrue(ThumbnailRules.rankApk("base.apk") > ThumbnailRules.rankApk("com.test.apk"));
        assertTrue(ThumbnailRules.rankApk("nested/base.APK") > ThumbnailRules.rankApk("nested/app.apk"));
        assertEquals(0,ThumbnailRules.rankApk("split_config.arm.apk"));
        assertEquals(0,ThumbnailRules.rankApk("config.en.apk"));
    }
    @Test public void invalidPathsAndNonApksAreNotCandidates() {
        for(String name:new String[]{"../base.apk","folder/../base.apk","/base.apk","app.apk.bak","manifest.json","split.apk"})
            assertEquals(name,0,ThumbnailRules.rankApk(name));
    }
    @Test public void extractionIsBounded() {
        assertFalse(ThumbnailRules.copyable(-1));
        assertTrue(ThumbnailRules.copyable(0));
        assertTrue(ThumbnailRules.copyable(ThumbnailRules.MAX_COPY));
        assertFalse(ThumbnailRules.copyable(ThumbnailRules.MAX_COPY+1));
    }
    @Test public void filenameExtensionIsCaseInsensitive() {
        assertEquals("apk",ThumbnailRules.extension("App.APK"));
        assertEquals("pdf",ThumbnailRules.extension("test.v2.PDF"));
        assertEquals("",ThumbnailRules.extension("plain"));
    }
}
