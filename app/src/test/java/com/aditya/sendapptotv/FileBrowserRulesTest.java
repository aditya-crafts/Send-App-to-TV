package com.aditya.sendapptotv;

import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class FileBrowserRulesTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void supportedPackageFormatsAreCaseInsensitive() {
        for (String name : new String[]{"app.apk","app.XAPK","app.ApkM"}) assertTrue(FileBrowserRules.isPackage(name));
        for (String name : new String[]{"app.apk.zip","apk","song.mp3","folder"}) assertFalse(FileBrowserRules.isPackage(name));
    }

    @Test public void packageModeRetainsFoldersButFiltersOtherFiles() throws Exception {
        File root = temp.newFolder("shared");
        File folder = new File(root, "Pictures"); assertTrue(folder.mkdir());
        File apk = new File(root, "test.APK"); assertTrue(apk.createNewFile());
        File text = new File(root, "note.txt"); assertTrue(text.createNewFile());
        File hidden = new File(root, ".hidden.apk"); assertTrue(hidden.createNewFile());
        assertTrue(FileBrowserRules.visible(root, folder, true));
        assertTrue(FileBrowserRules.visible(root, apk, true));
        assertFalse(FileBrowserRules.visible(root, text, true));
        assertTrue(FileBrowserRules.visible(root, text, false));
        assertFalse(FileBrowserRules.visible(root, hidden, false));
    }

    @Test public void traversalAndProtectedDirectoriesAreRejected() throws Exception {
        File root = temp.newFolder("shared");
        File outside = temp.newFolder("shared-other");
        assertTrue(FileBrowserRules.allowed(root, root));
        assertFalse(FileBrowserRules.allowed(root, outside));
        assertFalse(FileBrowserRules.allowed(root, new File(root,"../shared-other")));
        assertFalse(FileBrowserRules.allowed(root, new File(root,"Android/data/another.app/file.apk")));
        assertFalse(FileBrowserRules.allowed(root, new File(root,"Android/obb/another.app/main.obb")));
        assertTrue(FileBrowserRules.allowed(root, new File(root,"Android/media/music.mp3")));
        assertFalse(FileBrowserRules.allowed(root, new File(root,".secret/hidden.apk")));
    }

    @Test public void symlinkOutsideSharedStorageIsRejected() throws Exception {
        File root = temp.newFolder("shared");
        File outside = temp.newFile("outside.apk");
        File link = new File(root, "linked.apk");
        try {
    		Files.createSymbolicLink(link.toPath(), outside.toPath());
	     } 
	catch (java.nio.file.FileSystemException e) {
    		if (File.separatorChar == '\\'
            	&& e.getReason() != null
            	&& e.getReason().contains("required privilege")) {
        		org.junit.Assume.assumeNoException(
                	"Windows symbolic-link privilege unavailable", e);
    			}
    		throw e;
		}	
        assertFalse(FileBrowserRules.allowed(root, link));
        assertFalse(FileBrowserRules.visible(root, link, true));
    }

    @Test public void searchMatchesCaseInsensitively() {
        assertTrue(FileBrowserRules.matches("MovieBoxTV.APK", "  moviebox "));
        assertFalse(FileBrowserRules.matches("TV.apk", "music"));
        assertTrue(FileBrowserRules.matches("TV.apk", ""));
    }

    @Test public void allSortModesKeepFoldersBeforeFiles() {
        for (int sort : new int[]{FileBrowserRules.NAME,FileBrowserRules.NEWEST,FileBrowserRules.SIZE})
            assertTrue(FileBrowserRules.compare("Z",true,0,0,"A.apk",false,100,100,sort)<0);
        assertTrue(FileBrowserRules.compare("A",true,0,0,"B",true,0,0,FileBrowserRules.NAME)<0);
        assertTrue(FileBrowserRules.compare("a.apk",false,1,10,"b.apk",false,2,20,FileBrowserRules.NAME)<0);
        assertTrue(FileBrowserRules.compare("a.apk",false,1,10,"b.apk",false,2,20,FileBrowserRules.NEWEST)>0);
        assertTrue(FileBrowserRules.compare("a.apk",false,1,10,"b.apk",false,2,20,FileBrowserRules.SIZE)>0);
    }
}
