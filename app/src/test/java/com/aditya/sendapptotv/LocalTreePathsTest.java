package com.aditya.sendapptotv;
import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.HashMap;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
public class LocalTreePathsTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private Map<String,File> volumes()throws IOException{
        Map<String,File> result=new HashMap<>();
        result.put("primary",temp.newFolder("internal"));
        result.put("ABCD-1234",temp.newFolder("card"));
        return result;
    }
    @Test public void localInternalAndCard()throws Exception{
        Map<String,File> roots=volumes();
        assertEquals(new File(roots.get("primary"),"Download/My apps").getCanonicalFile(),LocalTreePaths.resolve("primary:Download/My apps",roots));
        assertEquals(new File(roots.get("ABCD-1234"),"Movies").getCanonicalFile(),LocalTreePaths.resolve("ABCD-1234:Movies",roots));
    }
    @Test public void rejectUnknownOrInvalidPaths()throws Exception{
        Map<String,File> roots=volumes();
        for(String id:new String[]{"cloud:Folder","primary:../Other","primary:/Download","primary:Download//folder","primary:Android/data/app","primary:Android/obb/app","primary:.hidden","primary:bad\nname","missing-colon"}){
            try{LocalTreePaths.resolve(id,roots);fail(id);}catch(IOException expected){}
        }
    }
       @Test public void rootAndColonInName() throws Exception {
        Map<String, File> roots = volumes();

        assertEquals(
                roots.get("primary").getCanonicalFile(),
                LocalTreePaths.resolve("primary:", roots));

        if (File.separatorChar == '\\') {
            try {
                LocalTreePaths.resolve("primary:Folder:2026", roots);
                fail("Windows should reject the invalid folder name");
            } catch (IOException expected) {
                // Expected on Windows.
            }
        } else {
            assertEquals(
                    new File(roots.get("primary"), "Folder:2026")
                            .getCanonicalFile(),
                    LocalTreePaths.resolve("primary:Folder:2026", roots));
        }
    }
}
